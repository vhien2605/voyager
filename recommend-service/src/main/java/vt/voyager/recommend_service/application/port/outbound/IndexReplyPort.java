package vt.voyager.recommend_service.application.port.outbound;

import java.util.UUID;
import vt.voyager.recommend_service.domain.value.IndexFailure;

/** Trả lời Saga; chỉ trả về khi broker đã nhận. */
public interface IndexReplyPort {

  void completed(UUID postId, long version);

  void rejected(UUID postId, long version, IndexFailure failure);
}
