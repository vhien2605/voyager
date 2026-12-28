package vt.voyager.place_service.application.usecase;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import vt.voyager.place_service.application.dto.PendingReview;
import vt.voyager.place_service.application.dto.ReviewDraft;
import vt.voyager.place_service.application.dto.ReviewForm;
import vt.voyager.place_service.application.dto.SavedReview;
import vt.voyager.place_service.application.port.inbound.ReviewWritePort;
import vt.voyager.place_service.domain.aggregate.Contributor;
import vt.voyager.place_service.domain.aggregate.Place;
import vt.voyager.place_service.domain.aggregate.Review;
import vt.voyager.place_service.domain.aggregate.ReviewPhoto;
import vt.voyager.place_service.domain.event.ImageRequested;
import vt.voyager.place_service.domain.exception.PlaceNotFoundException;
import vt.voyager.place_service.domain.exception.ReviewExistsException;
import vt.voyager.place_service.domain.exception.ReviewIdTakenException;
import vt.voyager.place_service.domain.exception.ReviewUnavailableException;
import vt.voyager.place_service.domain.exception.UploadMissingException;
import vt.voyager.place_service.domain.port.EventPublisherPort;
import vt.voyager.place_service.domain.port.UploadStoragePort;
import vt.voyager.place_service.domain.repository.ContributorRepository;
import vt.voyager.place_service.domain.repository.PlaceRatingRepository;
import vt.voyager.place_service.domain.repository.PlaceRepository;
import vt.voyager.place_service.domain.repository.ReviewPhotoRepository;
import vt.voyager.place_service.domain.repository.ReviewRepository;
import vt.voyager.place_service.domain.value.AiChoice;
import vt.voyager.place_service.domain.value.CriteriaSet;
import vt.voyager.place_service.domain.value.CriterionScores;
import vt.voyager.place_service.domain.value.PhotoId;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.ReviewComment;
import vt.voyager.place_service.domain.value.ReviewId;
import vt.voyager.place_service.domain.value.ReviewTags;
import vt.voyager.place_service.domain.value.UserId;
import vt.voyager.place_service.domain.value.VisitMonth;

/** Viết, sửa, xoá, đổi AI choice. Thứ tự khoá: Contributor, Review, ảnh, rồi dòng điểm. */
@RequiredArgsConstructor
public class ReviewWriteUseCase implements ReviewWritePort {
  private final PlaceRepository places;
  private final ReviewRepository reviews;
  private final PlaceRatingRepository ratings;
  private final ContributorRepository contributors;
  private final Clock clock;
  private final ReviewPhotoRepository photos;
  private final UploadStoragePort storage;
  private final EventPublisherPort events;

  @Override
  public PendingReview check(UserId author, ReviewId id, PlaceId placeId, ReviewForm form) {
    Instant now = now();
    var draft = draft(placeId, form, now);
    checkUploaded(draft.photos(), author, id, now);
    var review =
        Review.write(
            id,
            placeId,
            author,
            draft.scores(),
            draft.comment(),
            draft.tags(),
            draft.visitedMonth(),
            draft.aiChoice(),
            now);
    return new PendingReview(review, draft.photos());
  }

  @Override
  public SavedReview create(PendingReview pending) {
    Review review = pending.review();
    Contributor contributor = activeContributor(review.authorId());
    var sent = reviews.findById(review.id());
    if (sent.isPresent()) {
      if (!sent.get().authorId().equals(review.authorId())) {
        throw new ReviewIdTakenException();
      }
      return new SavedReview(sent.get(), false);
    }
    if (reviews.findByPlaceAndAuthor(review.placeId(), review.authorId()).isPresent()) {
      throw new ReviewExistsException();
    }
    contributor.send(review.createdAt());
    contributors.save(contributor);
    reviews.add(review);
    putPhotos(review, pending.photos(), review.createdAt());
    var rating = ratings.lock(review.placeId());
    rating.add(review.scores());
    ratings.save(rating);
    return new SavedReview(review, true);
  }

  @Override
  public ReviewDraft checkEdit(UserId editor, ReviewId id, ReviewForm form) {
    var review = reviews.findById(id).orElseThrow(ReviewUnavailableException::new);
    review.requireAuthor(editor);
    Instant now = now();
    var draft = draft(review.placeId(), form, now);
    checkUploaded(draft.photos(), editor, id, now);
    return draft;
  }

  @Override
  public Review edit(UserId editor, ReviewId id, long seenVersion, ReviewDraft draft) {
    activeContributor(editor);
    var review = reviews.lock(id).orElseThrow(ReviewUnavailableException::new);
    var old = review.scores();
    Instant now = now();
    review.edit(
        editor,
        seenVersion,
        draft.scores(),
        draft.comment(),
        draft.tags(),
        draft.visitedMonth(),
        now);
    review.chooseAi(editor, draft.aiChoice());
    reviews.save(review);
    putPhotos(review, draft.photos(), now);
    var rating = ratings.lock(review.placeId());
    rating.replace(old, review.scores());
    ratings.save(rating);
    return review;
  }

  @Override
  public void chooseAi(UserId chooser, ReviewId id, Boolean allowed, Integer noticeVersion) {
    var choice = AiChoice.of(allowed, noticeVersion, now());
    activeContributor(chooser);
    var review = reviews.lock(id).orElseThrow(ReviewUnavailableException::new);
    review.chooseAi(chooser, choice);
    reviews.save(review);
  }

  @Override
  public void delete(UserId deleter, ReviewId id) {
    activeContributor(deleter);
    var review = reviews.lock(id).orElseThrow(ReviewUnavailableException::new);
    review.requireAuthor(deleter);
    PhotoRemoval.remove(photos, events, photos.lockForReview(id, List.of()));
    reviews.delete(id);
    var rating = ratings.lock(review.placeId());
    rating.remove(review.scores());
    ratings.save(rating);
  }

  private Contributor activeContributor(UserId id) {
    var contributor = contributors.lock(id);
    contributor.requireActive();
    return contributor;
  }

  /**
   * Ngoài giao dịch: ảnh mới phải dùng được và file đã nằm trong kho. Ảnh đã thuộc chính đánh giá
   * này thì thôi, file gốc có thể đã được media-worker dọn.
   */
  private void checkUploaded(List<PhotoId> ids, UserId author, ReviewId review, Instant now) {
    for (var id : ids) {
      var photo = photos.findById(id).orElseThrow(UploadMissingException::new);
      if (!photo.attachedTo(review, author)) {
        photo.requireSendable(author, now);
        if (!storage.hasUpload(photo.objectKey())) {
          throw new UploadMissingException();
        }
      }
    }
  }

  /** Đặt ảnh của đánh giá đúng như {@code wanted}; kiểm lại dưới khoá vì ảnh có thể vừa đổi. */
  private void putPhotos(Review review, List<PhotoId> wanted, Instant now) {
    var locked =
        photos.lockForReview(review.id(), wanted).stream()
            .collect(Collectors.toMap(ReviewPhoto::id, Function.identity()));
    for (int position = 0; position < wanted.size(); position++) {
      var photo = locked.remove(wanted.get(position));
      if (photo == null) {
        throw new UploadMissingException();
      }
      if (photo.attachedTo(review.id(), review.authorId())) {
        photo.moveTo(position);
      } else {
        photo.attach(review.id(), review.authorId(), position, now);
        events.publish(
            new ImageRequested(photo.id().value(), photo.ownerId().value(), photo.objectKey()));
      }
      photos.save(photo);
    }
    // Còn lại chỉ là ảnh cũ của đánh giá mà người viết đã bỏ.
    PhotoRemoval.remove(photos, events, locked.values());
  }

  private ReviewDraft draft(PlaceId placeId, ReviewForm form, Instant now) {
    Place place = places.findById(placeId).orElseThrow(PlaceNotFoundException::new);
    return new ReviewDraft(
        CriterionScores.of(CriteriaSet.of(place.categories()), form.scores()),
        new ReviewComment(form.comment()),
        ReviewTags.of(form.tags()),
        VisitMonth.parse(form.visitedMonth(), now),
        AiChoice.of(form.aiAllowed(), form.aiNoticeVersion(), now),
        ReviewPhoto.ids(form.photoIds()));
  }

  /** PostgreSQL giữ tới micro giây; cắt sẵn để bản trả về giống bản đọc lại. */
  private Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.MILLIS);
  }
}
