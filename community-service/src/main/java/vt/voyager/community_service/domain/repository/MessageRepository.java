package vt.voyager.community_service.domain.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.community_service.domain.value.Message;
import vt.voyager.community_service.domain.value.MessageWindow;
import vt.voyager.community_service.domain.value.UserId;

public interface MessageRepository {
  /** Không ghi {@code message.replyTo()}: trích dẫn chỉ lưu số tin gốc. */
  void add(UUID conversation, Message message, Long replyToSeq);

  /** Xoá chữ và trích dẫn của tin, đánh dấu đã thu hồi. */
  void recall(UUID conversation, long seq, Instant at);

  void removeAll(UUID conversation);

  Optional<Message> find(UUID conversation, long seq);

  Optional<Message> findSent(UUID conversation, UserId sender, UUID clientMessageId);

  /** Xếp theo số tăng dần. */
  List<Message> find(UUID conversation, MessageWindow window);
}
