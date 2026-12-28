package vt.voyager.place_service.application.usecase;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import vt.voyager.place_service.application.dto.PreparedUploads;
import vt.voyager.place_service.application.port.inbound.ReviewPhotoPort;
import vt.voyager.place_service.domain.aggregate.ReviewPhoto;
import vt.voyager.place_service.domain.event.MediaDeleteRequested;
import vt.voyager.place_service.domain.exception.InvalidReviewException;
import vt.voyager.place_service.domain.port.EventPublisherPort;
import vt.voyager.place_service.domain.port.UploadStoragePort;
import vt.voyager.place_service.domain.repository.ContributorRepository;
import vt.voyager.place_service.domain.repository.ReviewPhotoRepository;
import vt.voyager.place_service.domain.value.PhotoError;
import vt.voyager.place_service.domain.value.PhotoFile;
import vt.voyager.place_service.domain.value.PhotoId;
import vt.voyager.place_service.domain.value.PhotoUpload;
import vt.voyager.place_service.domain.value.ReviewId;
import vt.voyager.place_service.domain.value.UserId;

/** Xin link, nhận kết quả xử lý, dọn ảnh dở. */
@RequiredArgsConstructor
public class ReviewPhotoUseCase implements ReviewPhotoPort {
  private static final Duration UPLOAD_LINK = Duration.ofMinutes(10);
  private static final int CLEANUP_BATCH = 100;

  private final ReviewPhotoRepository photos;
  private final ContributorRepository contributors;
  private final UploadStoragePort storage;
  private final EventPublisherPort events;
  private final Clock clock;

  @Override
  public PreparedUploads prepare(UserId owner, List<PhotoFile> files) {
    if (files.isEmpty() || !ReviewPhoto.fitsOneReview(files.size())) {
      throw new InvalidReviewException("files", "Chọn từ 1 tới 5 ảnh");
    }
    Instant now = now();
    var requested =
        files.stream()
            .map(f -> ReviewPhoto.request(new PhotoId(UUID.randomUUID()), owner, now))
            .toList();
    var uploads =
        java.util.stream.IntStream.range(0, files.size())
            .mapToObj(
                i ->
                    new PhotoUpload(
                        requested.get(i).objectKey(),
                        files.get(i).contentType(),
                        files.get(i).size()))
            .toList();
    var urls = storage.presignUploads(uploads, UPLOAD_LINK);
    return new PreparedUploads(owner, requested, urls, now.plus(UPLOAD_LINK));
  }

  @Override
  public void store(PreparedUploads uploads) {
    contributors.lock(uploads.owner()).requireActive();
    uploads.photos().forEach(photos::add);
  }

  @Override
  public List<ReviewPhoto> of(ReviewId reviewId) {
    return photos.findByReview(reviewId);
  }

  @Override
  public Map<ReviewId, List<ReviewPhoto>> shownOf(List<ReviewId> reviewIds) {
    return photos.findShown(reviewIds).stream()
        .collect(Collectors.groupingBy(ReviewPhoto::reviewId));
  }

  @Override
  public void ready(PhotoId id, UUID assetId, Integer width, Integer height) {
    var photo = photos.lock(id).orElse(null);
    if (photo != null && photo.ready(assetId, width, height)) {
      photos.save(photo);
    } else if (photo == null || !assetId.equals(photo.assetId())) {
      // Ảnh đã bị bỏ hoặc đã thành hỏng: file vừa tạo không ai dùng được.
      events.publish(new MediaDeleteRequested(assetId));
    }
  }

  @Override
  public void failed(PhotoId id, PhotoError error) {
    photos
        .lock(id)
        .filter(photo -> photo.fail(error))
        .ifPresent(photos::save);
  }

  @Override
  public boolean cleanUp() {
    Instant now = now();
    var stale =
        photos.lockStale(
            now.minus(ReviewPhoto.SEND_WITHIN),
            now.minus(ReviewPhoto.GIVE_UP_AFTER),
            CLEANUP_BATCH);
    for (var photo : stale) {
      if (photo.unusedTooLong(now)) {
        photos.delete(photo.id());
      } else if (photo.giveUp(now)) {
        photos.save(photo);
      }
    }
    return stale.size() == CLEANUP_BATCH;
  }

  private Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.MILLIS);
  }
}
