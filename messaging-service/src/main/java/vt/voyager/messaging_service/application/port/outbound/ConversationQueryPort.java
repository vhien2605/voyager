package vt.voyager.messaging_service.application.port.outbound;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import vt.voyager.messaging_service.application.dto.ConversationSummary;
import vt.voyager.messaging_service.domain.value.PageCursor;
import vt.voyager.messaging_service.domain.value.UserId;

/** Đọc danh sách cuộc trò chuyện của một người. */
public interface ConversationQueryPort {
  /** Các cuộc trò chuyện có tin, tin cuối mới nhất trước, tối đa {@code limit}. */
  List<ConversationSummary> summaries(UserId user, PageCursor after, int limit);

  /** Cùng dòng đó cho đúng những cuộc này; cuộc người này không ở trong thì không có. */
  List<ConversationSummary> summaries(UserId user, Collection<UUID> ids);

  /** Số cuộc trò chuyện của người này có tin sau Đã xem, trừ cuộc đã tắt thông báo. */
  int unreadCount(UserId user);
}
