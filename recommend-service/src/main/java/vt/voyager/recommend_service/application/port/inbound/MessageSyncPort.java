package vt.voyager.recommend_service.application.port.inbound;

import java.util.Collection;
import java.util.UUID;
import vt.voyager.recommend_service.domain.value.MessageRef;

public interface MessageSyncPort {

  /** Chép trạng thái hiện tại của các tin này ở nguồn. */
  void sync(Collection<MessageRef> messages);

  void removeConversation(UUID conversation);

  /** Một lượt đối chiếu, nếu tới hạn; trả số tin đã đọc từ nguồn. */
  int reconcile();

  /** Xoá hẳn các bản đã xoá khỏi file; trả số bản còn lại. */
  long purgeDeleted();
}
