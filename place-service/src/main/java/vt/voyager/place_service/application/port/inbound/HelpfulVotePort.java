package vt.voyager.place_service.application.port.inbound;

import vt.voyager.place_service.application.dto.VoteResult;
import vt.voyager.place_service.domain.value.HelpfulChoice;
import vt.voyager.place_service.domain.value.ReviewId;
import vt.voyager.place_service.domain.value.UserId;

public interface HelpfulVotePort {
  /** Ngoài giao dịch: người này có thấy đánh giá không, và còn lượt không. */
  void check(UserId voter, ReviewId id);

  /** Trong một giao dịch; {@code choice} null là bỏ lựa chọn. */
  VoteResult vote(UserId voter, ReviewId id, HelpfulChoice choice);
}
