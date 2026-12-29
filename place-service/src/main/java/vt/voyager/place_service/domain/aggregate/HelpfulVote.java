package vt.voyager.place_service.domain.aggregate;

import vt.voyager.place_service.domain.value.HelpfulChoice;
import vt.voyager.place_service.domain.value.ReviewId;
import vt.voyager.place_service.domain.value.UserId;

/** Lựa chọn Có hay Không của một người cho một đánh giá; mỗi người tối đa một. */
public class HelpfulVote {
  private final ReviewId reviewId;
  private final UserId voterId;
  private boolean useful;
  private boolean hidden;

  public HelpfulVote(ReviewId reviewId, UserId voterId, boolean useful, boolean hidden) {
    this.reviewId = reviewId;
    this.voterId = voterId;
    this.useful = useful;
    this.hidden = hidden;
  }

  public static HelpfulVote cast(ReviewId reviewId, UserId voterId, HelpfulChoice choice) {
    return new HelpfulVote(reviewId, voterId, choice == HelpfulChoice.YES, false);
  }

  public void change(HelpfulChoice choice) {
    useful = choice == HelpfulChoice.YES;
  }

  public void hide() {
    hidden = true;
  }

  public void show() {
    hidden = false;
  }

  /** Phần lượt này góp vào số Có đang đếm. */
  public int countsYes() {
    return useful && !hidden ? 1 : 0;
  }

  public int countsNo() {
    return !useful && !hidden ? 1 : 0;
  }

  public ReviewId reviewId() {
    return reviewId;
  }

  public UserId voterId() {
    return voterId;
  }

  public HelpfulChoice choice() {
    return useful ? HelpfulChoice.YES : HelpfulChoice.NO;
  }

  public boolean hidden() {
    return hidden;
  }
}
