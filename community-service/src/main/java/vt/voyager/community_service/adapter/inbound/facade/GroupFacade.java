package vt.voyager.community_service.adapter.inbound.facade;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.ConversationResponse;
import vt.voyager.community_service.application.dto.CreatedGroup;
import vt.voyager.community_service.application.port.inbound.GroupPort;

/** Câu hỏi user-service đi trước, chỉ bước ghi nằm trong giao dịch. */
@Component
@RequiredArgsConstructor
public class GroupFacade {
  private final GroupPort groups;
  private final TransactionTemplate transactions;
  private final ConversationFacade conversations;

  public record Created(ConversationResponse group, boolean created) {}

  public Created create(UUID me, UUID clientRequestId, String name, List<UUID> memberIds) {
    var result =
        groups
            .existing(me, clientRequestId, name, memberIds)
            .map(id -> new CreatedGroup(id, false))
            .orElseGet(
                () ->
                    transactions.execute(
                        status -> groups.create(me, clientRequestId, name, memberIds)));
    return new Created(conversations.view(me, result.id()), result.created());
  }

  public ConversationResponse rename(UUID me, UUID id, String name, long version) {
    transactions.executeWithoutResult(status -> groups.rename(me, id, name, version));
    return conversations.view(me, id);
  }

  public ConversationResponse add(UUID me, UUID id, List<UUID> userIds) {
    groups.checkAdd(me, id, userIds);
    transactions.executeWithoutResult(status -> groups.add(me, id, userIds));
    return conversations.view(me, id);
  }

  public void remove(UUID me, UUID id, UUID user) {
    transactions.executeWithoutResult(status -> groups.remove(me, id, user));
  }
}
