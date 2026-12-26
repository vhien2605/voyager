package vt.voyager.community_service.application.port.outbound;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import vt.voyager.community_service.application.dto.OwnSignals;
import vt.voyager.community_service.domain.value.UserId;

/**
 * Tương tác dùng để chọn bài: cảm xúc đặt lên chính bài, bình luận, câu trả lời, bài chia sẻ đã hiện
 * (N3).
 */
public interface FeedSignalsPort {
  /** Nhiều nhất 100 hashtag và 100 người đăng, từ 200 bài mình tương tác gần nhất. */
  OwnSignals mine(UserId me);

  /** Bài người khác đăng sau {@code since} mà mình đang có tương tác. */
  Set<UUID> seen(UserId me, Instant since);

  /**
   * Nhiều nhất 2.000 bài bạn bè tương tác sau {@code since} (mỗi bạn 20 việc gần nhất), bài nhiều
   * bạn hơn đứng trước.
   */
  List<UUID> friendPosts(Set<UserId> friends, Instant since);
}
