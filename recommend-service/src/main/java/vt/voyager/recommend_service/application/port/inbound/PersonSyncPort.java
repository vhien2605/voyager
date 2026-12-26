package vt.voyager.recommend_service.application.port.inbound;

import java.util.List;
import java.util.UUID;

public interface PersonSyncPort {

  /** Chép trạng thái hiện tại của những người này ở nguồn. */
  void refresh(List<UUID> ids);

  /** Một event đã quá hạn thử: đọc lại toàn bộ ở lượt kế tiếp. */
  void requestReread();

  /** Đọc lại toàn bộ nếu tới hạn; trả số người đã đọc. */
  int reconcile();
}
