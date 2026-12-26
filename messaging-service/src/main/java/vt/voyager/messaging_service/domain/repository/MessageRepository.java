package vt.voyager.messaging_service.domain.repository;

import java.util.Optional;
import vt.voyager.messaging_service.domain.aggregate.Message;
import vt.voyager.messaging_service.domain.value.ConversationId;
import vt.voyager.messaging_service.domain.value.MessageId;

public interface MessageRepository extends Repository<Message> {
  void add(Message message);

  /** Ghi lại chữ, số tin được trả lời và giờ thu hồi. */
  void save(Message message);

  /** Chỉ dòng của tin, không có trích dẫn và file. */
  Optional<Message> find(MessageId id);

  void removeAll(ConversationId conversation);
}
