package vt.voyager.recommend_service.application.port.inbound;

import java.util.List;
import java.util.UUID;
import vt.voyager.recommend_service.application.dto.MessageHit;

public interface MessageSearchPort {

  /** Mới nhất trước, sau {@code after} nếu có. */
  List<MessageHit> search(String query, List<UUID> conversations, MessageHit after, int size);
}
