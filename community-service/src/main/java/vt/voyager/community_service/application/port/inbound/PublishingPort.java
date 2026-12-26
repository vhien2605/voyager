package vt.voyager.community_service.application.port.inbound;

import java.util.List;
import java.util.UUID;
import vt.voyager.community_service.application.dto.PostView;
import vt.voyager.community_service.application.dto.PublishingTurn;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.value.PostVisibility;
import vt.voyager.community_service.domain.value.Viewer;

/** Kết quả của Saga, đăng lại, bỏ, thu hẹp mức xem và việc dọn (ADR-001, ADR-002). */
public interface PublishingPort {
  /** Trong giao dịch. Kết quả lập chỉ mục; của lượt cũ hay của bài đã xoá thì bỏ qua. */
  void answer(UUID postId, long version, boolean indexed);

  /** Các lượt đã quá 20 giây, mỗi lượt một giao dịch {@link #answer} không thành công. */
  List<PublishingTurn> overdue();

  /** Ngoài giao dịch: chỉ người đăng, bài khác trả lời như không có. */
  Viewer authorizeOwn(UUID me, boolean moderator, UUID postId);

  /** Trong giao dịch. */
  Post retry(Viewer author, UUID postId);

  /** Trong giao dịch. */
  void discard(UUID postId);

  /** Ngoài giao dịch: người đăng, bài đang hiện, mức xem hợp lệ. */
  Viewer authorizeNarrowing(UUID me, boolean moderator, UUID postId);

  /** Trong giao dịch. */
  Post narrow(Viewer author, UUID postId, PostVisibility visibility);

  /** Ngoài giao dịch. */
  PostView view(Viewer author, Post post);

  /** Bài huỷ và Draft hỏng đã quá 7 ngày, mỗi mã một giao dịch {@link #drop}. */
  List<UUID> expired();

  /** Trong giao dịch. */
  void drop(UUID postId);
}
