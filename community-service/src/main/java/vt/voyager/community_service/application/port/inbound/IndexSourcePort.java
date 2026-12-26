package vt.voyager.community_service.application.port.inbound;

import java.util.List;
import java.util.UUID;
import vt.voyager.community_service.application.dto.HashtagActivity;
import vt.voyager.community_service.application.dto.IndexPage;
import vt.voyager.community_service.application.dto.PostSource;

/** Cho recommend-service đọc thứ nó lập chỉ mục. Chỉ đọc, không mở giao dịch. */
public interface IndexSourcePort {
  /** Bài không còn thì vắng mặt. */
  List<PostSource> posts(List<UUID> ids);

  /** Các bài đứng sau {@code after} theo mã; trống là từ đầu. */
  IndexPage<PostSource, UUID> postsAfter(UUID after, int limit);

  /** Các thẻ đứng sau {@code after} theo byte; trống là từ đầu. */
  IndexPage<HashtagActivity, String> hashtags(String after, int size);
}
