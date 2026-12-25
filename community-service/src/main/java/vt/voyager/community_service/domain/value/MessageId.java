package vt.voyager.community_service.domain.value;

import java.util.Objects;

/** Tin nào của cuộc trò chuyện nào. */
public record MessageId(ConversationId conversation, long seq) {
  public MessageId {
    Objects.requireNonNull(conversation);
  }
}
