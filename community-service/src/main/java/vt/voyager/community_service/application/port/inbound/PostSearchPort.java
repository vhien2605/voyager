package vt.voyager.community_service.application.port.inbound;

import java.util.UUID;
import vt.voyager.community_service.application.dto.PostPage;
import vt.voyager.community_service.domain.value.PostPosition;

public interface PostSearchPort {
  /**
   * @param after chỗ đã đọc tới trong câu trả lời của chỉ mục; trống là từ đầu
   */
  PostPage posts(UUID me, String q, PostPosition after, Integer size);
}
