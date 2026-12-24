package vt.voyager.community_service.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.ConversationResponse;
import vt.voyager.community_service.application.port.inbound.ConversationPort;

@Component
@RequiredArgsConstructor
public class ConversationFacade {
  private final ConversationPort conversations;
  private final TransactionTemplate transactions;

  /** Chỉ bước tạo nằm trong giao dịch: hỏi user-service thì không giữ kết nối database. */
  public ConversationResponse openDirect(UUID me, UUID other) {
    var id =
        conversations
            .existingDirect(me, other)
            .orElseGet(
                () -> transactions.execute(status -> conversations.createDirect(me, other)));
    return view(me, id);
  }

  public ConversationResponse view(UUID me, UUID id) {
    var view = conversations.view(me, id);
    var it = view.conversation();
    return new ConversationResponse(
        it.id(),
        it.kind().name(),
        it.name(),
        it.version(),
        it.lastSeq(),
        view.canSend(),
        view.blockedByMe(),
        it.members().stream()
            .map(
                member -> {
                  var person = view.people().get(member.userId());
                  return new ConversationResponse.MemberResponse(
                      member.userId().value(),
                      person.username(),
                      person.displayName(),
                      new ConversationResponse.AvatarResponse(person.url512(), person.url128()),
                      member.role().name(),
                      member.deliveredSeq(),
                      member.readSeq());
                })
            .toList());
  }
}
