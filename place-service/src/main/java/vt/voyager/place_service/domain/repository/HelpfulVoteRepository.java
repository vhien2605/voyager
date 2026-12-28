package vt.voyager.place_service.domain.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import vt.voyager.place_service.domain.aggregate.HelpfulVote;
import vt.voyager.place_service.domain.value.ReviewId;
import vt.voyager.place_service.domain.value.UserId;

/** Ghi lượt của một đánh giá chỉ khi đang giữ khoá dòng đánh giá đó. */
public interface HelpfulVoteRepository {
  Optional<HelpfulVote> find(ReviewId reviewId, UserId voterId);

  /** Lượt của người này trên các đánh giá đã cho. */
  List<HelpfulVote> findByVoter(UserId voterId, Collection<ReviewId> reviewIds);

  /** Mọi lượt của một người, khoá tới hết giao dịch. */
  List<HelpfulVote> lockByVoter(UserId voterId);

  void add(HelpfulVote vote);

  void save(HelpfulVote vote);

  void delete(HelpfulVote vote);
}
