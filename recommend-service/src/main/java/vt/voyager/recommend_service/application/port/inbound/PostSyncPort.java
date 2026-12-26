package vt.voyager.recommend_service.application.port.inbound;

import java.util.List;
import vt.voyager.recommend_service.application.dto.IndexCommand;
import vt.voyager.recommend_service.application.dto.PostChange;

public interface PostSyncPort {

  /**
   * Chép các bài của lệnh Saga, chờ tới khi tìm được rồi trả lời. Trả vị trí các lệnh chưa xong,
   * theo thứ tự nên thử lại.
   */
  List<Integer> publish(List<IndexCommand> commands);

  /** Chép trạng thái hiện tại của các bài này ở nguồn. */
  void refresh(List<PostChange> changes);

  /** Một event đã quá hạn thử: đọc lại toàn bộ ở lượt kế tiếp. */
  void requestReread();

  /** Đọc lại toàn bộ nếu tới hạn; trả số bài đã đọc. */
  int reconcile();

  long purgeDeleted();
}
