package vt.voyager.messaging_service.application.port.outbound;

import java.util.List;
import vt.voyager.messaging_service.application.dto.GalleryItem;
import vt.voyager.messaging_service.domain.value.ConversationId;
import vt.voyager.messaging_service.domain.value.GalleryWindow;

/** Đọc file cho trang xem lại. */
public interface AttachmentQueryPort {
  /** File đã xử lý xong, tin mới trước, trong một tin thì file cuối trước. */
  List<GalleryItem> gallery(ConversationId conversation, GalleryWindow window, int limit);
}
