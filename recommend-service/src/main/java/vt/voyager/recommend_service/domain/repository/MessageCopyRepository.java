package vt.voyager.recommend_service.domain.repository;

import java.util.Collection;
import java.util.UUID;
import vt.voyager.recommend_service.domain.aggregate.MessageCopy;

public interface MessageCopyRepository extends Repository<MessageCopy> {

  /** Bản cũ hơn bản đang có bị bỏ qua. */
  void saveAll(Collection<MessageCopy> copies);

  /** Xoá mọi bản sao của các cuộc trò chuyện này. */
  void removeConversations(Collection<UUID> conversations);
}
