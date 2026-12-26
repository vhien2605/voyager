package vt.voyager.recommend_service.adapter.inbound.facade;

import java.util.Collection;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.recommend_service.application.port.inbound.MessageSyncPort;
import vt.voyager.recommend_service.domain.value.MessageRef;

@Component
@RequiredArgsConstructor
public class MessageSyncFacade {
  private final MessageSyncPort messages;

  public void sync(Collection<MessageRef> changed) {
    messages.sync(changed);
  }

  public void removeConversation(UUID conversation) {
    messages.removeConversation(conversation);
  }

  public int reconcile() {
    return messages.reconcile();
  }

  public long purgeDeleted() {
    return messages.purgeDeleted();
  }
}
