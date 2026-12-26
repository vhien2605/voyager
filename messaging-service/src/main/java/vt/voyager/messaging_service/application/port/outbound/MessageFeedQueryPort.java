package vt.voyager.messaging_service.application.port.outbound;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import vt.voyager.messaging_service.application.dto.FeedCursor;
import vt.voyager.messaging_service.application.dto.FeedMessage;
import vt.voyager.messaging_service.domain.value.MessageId;

/** Đọc tin gốc cho Search index đối chiếu, không xét người xem: chỉ service được cấp quyền gọi tới. */
public interface MessageFeedQueryPort {
  /** Trạng thái hiện tại; tin không còn thì không có trong kết quả. */
  List<FeedMessage> find(List<MessageId> ids);

  /** Các tin gửi hoặc thu hồi sau vị trí này, cũ trước. */
  List<FeedMessage> changedAfter(FeedCursor after, int limit);

  /** Các cuộc trò chuyện đã bị xoá từ lúc này; chỉ nhớ 30 ngày. */
  List<UUID> removedSince(Instant since);
}
