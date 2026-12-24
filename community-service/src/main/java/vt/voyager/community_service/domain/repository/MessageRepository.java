package vt.voyager.community_service.domain.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.community_service.domain.value.Message;
import vt.voyager.community_service.domain.value.MessageWindow;
import vt.voyager.community_service.domain.value.UserId;

public interface MessageRepository {
  void add(UUID conversation, Message message);

  Optional<Message> find(UUID conversation, long seq);

  Optional<Message> findSent(UUID conversation, UserId sender, UUID clientMessageId);

  /** Xếp theo số tăng dần. */
  List<Message> find(UUID conversation, MessageWindow window);
}
