package vt.voyager.community_service.application.port.outbound;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import vt.voyager.community_service.application.dto.HashtagActivity;
import vt.voyager.community_service.application.dto.PostSourceRow;
import vt.voyager.community_service.domain.value.UserId;

public interface IndexSourceQueryPort {
  List<PostSourceRow> posts(Collection<UUID> ids);

  /** Theo mã tăng dần, đứng sau {@code after}; trống là từ đầu. */
  List<PostSourceRow> postsAfter(UUID after, int limit);

  /** Theo thẻ tăng dần (byte), mọi thẻ còn bài Công khai đang hiện đứng sau {@code after}. */
  List<HashtagActivity> hashtags(String after, int limit, Set<UserId> locked, Instant now);
}
