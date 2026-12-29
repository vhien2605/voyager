package vt.voyager.place_service.domain.aggregate;

import java.time.Instant;
import vt.voyager.place_service.domain.exception.NotReviewAuthorException;
import vt.voyager.place_service.domain.exception.OwnReviewException;
import vt.voyager.place_service.domain.exception.VersionConflictException;
import vt.voyager.place_service.domain.value.AiChoice;
import vt.voyager.place_service.domain.value.CriterionScores;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.ReviewComment;
import vt.voyager.place_service.domain.value.ReviewId;
import vt.voyager.place_service.domain.value.ReviewTags;
import vt.voyager.place_service.domain.value.UserId;
import vt.voyager.place_service.domain.value.VisitMonth;

/** Đánh giá của một User cho một địa điểm. */
public class Review {
  private final ReviewId id;
  private final PlaceId placeId;
  private final UserId authorId;
  private final Instant createdAt;
  // Số lượt Có được cộng bằng SQL dưới khoá dòng Review vì chỉ là con số đếm; ở đây chỉ đọc.
  private final int helpfulCount;
  private CriterionScores scores;
  private ReviewComment comment;
  private ReviewTags tags;
  private VisitMonth visitedMonth;
  private AiChoice aiChoice;
  private boolean hidden;
  private long version;
  private Instant editedAt;

  /** Dựng lại từ nơi lưu. */
  public Review(
      ReviewId id,
      PlaceId placeId,
      UserId authorId,
      CriterionScores scores,
      ReviewComment comment,
      ReviewTags tags,
      VisitMonth visitedMonth,
      AiChoice aiChoice,
      int helpfulCount,
      boolean hidden,
      long version,
      Instant createdAt,
      Instant editedAt) {
    this.id = id;
    this.placeId = placeId;
    this.authorId = authorId;
    this.scores = scores;
    this.comment = comment;
    this.tags = tags;
    this.visitedMonth = visitedMonth;
    this.aiChoice = aiChoice;
    this.helpfulCount = helpfulCount;
    this.hidden = hidden;
    this.version = version;
    this.createdAt = createdAt;
    this.editedAt = editedAt;
  }

  public static Review write(
      ReviewId id,
      PlaceId placeId,
      UserId authorId,
      CriterionScores scores,
      ReviewComment comment,
      ReviewTags tags,
      VisitMonth visitedMonth,
      AiChoice aiChoice,
      Instant now) {
    return new Review(
        id, placeId, authorId, scores, comment, tags, visitedMonth, aiChoice, 0, false, 0, now, null);
  }

  public void requireAuthor(UserId user) {
    if (!authorId.equals(user)) {
      throw new NotReviewAuthorException();
    }
  }

  public void requireVersion(long seenVersion) {
    if (seenVersion != version) {
      throw new VersionConflictException();
    }
  }

  public void requireVoter(UserId voter) {
    if (authorId.equals(voter)) {
      throw new OwnReviewException();
    }
  }

  /** Thay toàn bộ nội dung; {@code seenVersion} là bản người sửa đang thấy (D26). */
  public void edit(
      UserId editor,
      long seenVersion,
      CriterionScores newScores,
      ReviewComment newComment,
      ReviewTags newTags,
      VisitMonth newVisitedMonth,
      Instant now) {
    requireAuthor(editor);
    requireVersion(seenVersion);
    scores = newScores;
    comment = newComment;
    tags = newTags;
    visitedMonth = newVisitedMonth;
    version++;
    editedAt = now;
  }

  /** Không tính là sửa: version và thứ tự giữ nguyên (D18). */
  public void chooseAi(UserId chooser, AiChoice choice) {
    requireAuthor(chooser);
    aiChoice = choice;
  }

  public void hide() {
    hidden = true;
  }

  public void show() {
    hidden = false;
  }

  public ReviewId id() {
    return id;
  }

  public PlaceId placeId() {
    return placeId;
  }

  public UserId authorId() {
    return authorId;
  }

  public CriterionScores scores() {
    return scores;
  }

  public ReviewComment comment() {
    return comment;
  }

  public ReviewTags tags() {
    return tags;
  }

  public VisitMonth visitedMonth() {
    return visitedMonth;
  }

  public AiChoice aiChoice() {
    return aiChoice;
  }

  public int helpfulCount() {
    return helpfulCount;
  }

  public boolean hidden() {
    return hidden;
  }

  public long version() {
    return version;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public Instant editedAt() {
    return editedAt;
  }
}
