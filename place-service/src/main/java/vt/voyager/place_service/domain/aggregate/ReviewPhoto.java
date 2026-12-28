package vt.voyager.place_service.domain.aggregate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import vt.voyager.place_service.domain.exception.InvalidReviewException;
import vt.voyager.place_service.domain.exception.UploadMissingException;
import vt.voyager.place_service.domain.value.PhotoError;
import vt.voyager.place_service.domain.value.PhotoId;
import vt.voyager.place_service.domain.value.PhotoStatus;
import vt.voyager.place_service.domain.value.ReviewId;
import vt.voyager.place_service.domain.value.UserId;

/** Ảnh của một đánh giá, từ lúc xin link tới lúc media-worker xử lý xong hoặc hỏng. */
public class ReviewPhoto {
  private static final int MAX_PER_REVIEW = 5;
  /** Xin link rồi phải gửi trong khoảng này. */
  public static final Duration SEND_WITHIN = Duration.ofHours(1);
  /** Chờ xử lý lâu hơn thế thì thành hỏng. */
  public static final Duration GIVE_UP_AFTER = Duration.ofHours(24);

  private final PhotoId id;
  private final UserId ownerId;
  private final String objectKey;
  private final Instant createdAt;
  private ReviewId reviewId;
  private Integer position;
  private PhotoStatus status;
  private Instant processingAt;
  private UUID assetId;
  private Integer width;
  private Integer height;
  private PhotoError error;

  /** Dựng lại từ nơi lưu. */
  public ReviewPhoto(
      PhotoId id,
      UserId ownerId,
      ReviewId reviewId,
      Integer position,
      PhotoStatus status,
      String objectKey,
      UUID assetId,
      Integer width,
      Integer height,
      PhotoError error,
      Instant createdAt,
      Instant processingAt) {
    this.id = id;
    this.ownerId = ownerId;
    this.reviewId = reviewId;
    this.position = position;
    this.status = status;
    this.objectKey = objectKey;
    this.assetId = assetId;
    this.width = width;
    this.height = height;
    this.error = error;
    this.createdAt = createdAt;
    this.processingAt = processingAt;
  }

  /** Ảnh vừa xin link, chờ tải lên. */
  public static ReviewPhoto request(PhotoId id, UserId ownerId, Instant now) {
    return new ReviewPhoto(
        id,
        ownerId,
        null,
        null,
        PhotoStatus.UPLOADING,
        "review/" + id.value(),
        null,
        null,
        null,
        null,
        now,
        null);
  }

  /** Số ảnh xin link một lần, cũng là số ảnh của một đánh giá. */
  public static boolean fitsOneReview(int count) {
    return count <= MAX_PER_REVIEW;
  }

  /** Mã ảnh gửi kèm đánh giá, theo thứ tự muốn hiện; vắng là không có ảnh. */
  public static List<PhotoId> ids(List<String> raw) {
    if (raw == null) {
      return List.of();
    }
    if (!fitsOneReview(raw.size()) || raw.stream().distinct().count() != raw.size()) {
      throw new InvalidReviewException("photoIds", "Tối đa 5 ảnh, không trùng nhau");
    }
    try {
      return raw.stream().map(it -> new PhotoId(UUID.fromString(it))).toList();
    } catch (IllegalArgumentException | NullPointerException e) {
      // Chữ không phải mã thì cũng là ảnh chưa từng tải lên.
      throw new UploadMissingException();
    }
  }

  public boolean attachedTo(ReviewId review, UserId user) {
    return review.equals(reviewId) && ownerId.equals(user);
  }

  /** Của người này, chưa dùng và còn trong 1 giờ. */
  public void requireSendable(UserId user, Instant now) {
    if (!ownerId.equals(user) || status != PhotoStatus.UPLOADING || unusedTooLong(now)) {
      throw new UploadMissingException();
    }
  }

  public boolean unusedTooLong(Instant now) {
    return status == PhotoStatus.UPLOADING && !createdAt.isAfter(now.minus(SEND_WITHIN));
  }

  /** Gắn vào đánh giá và chờ xử lý. */
  public void attach(ReviewId review, UserId user, int newPosition, Instant now) {
    requireSendable(user, now);
    reviewId = review;
    position = newPosition;
    status = PhotoStatus.PROCESSING;
    processingAt = now;
  }

  public void moveTo(int newPosition) {
    position = newPosition;
  }

  /** Chỉ ảnh đang chờ xử lý mới đổi; false khi không đổi gì. */
  public boolean ready(UUID asset, Integer newWidth, Integer newHeight) {
    if (status != PhotoStatus.PROCESSING) {
      return false;
    }
    status = PhotoStatus.READY;
    assetId = asset;
    width = newWidth;
    height = newHeight;
    return true;
  }

  public boolean fail(PhotoError reason) {
    if (status != PhotoStatus.PROCESSING) {
      return false;
    }
    status = PhotoStatus.FAILED;
    error = reason;
    return true;
  }

  /** Chờ xử lý quá {@link #GIVE_UP_AFTER} thì thành hỏng. */
  public boolean giveUp(Instant now) {
    return status == PhotoStatus.PROCESSING
        && processingAt.isBefore(now.minus(GIVE_UP_AFTER))
        && fail(PhotoError.PROCESSING_FAILED);
  }

  public PhotoId id() {
    return id;
  }

  public UserId ownerId() {
    return ownerId;
  }

  public ReviewId reviewId() {
    return reviewId;
  }

  public Integer position() {
    return position;
  }

  public PhotoStatus status() {
    return status;
  }

  public String objectKey() {
    return objectKey;
  }

  public UUID assetId() {
    return assetId;
  }

  public Integer width() {
    return width;
  }

  public Integer height() {
    return height;
  }

  public PhotoError error() {
    return error;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public Instant processingAt() {
    return processingAt;
  }
}
