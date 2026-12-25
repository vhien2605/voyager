package vt.voyager.community_service.application;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import vt.voyager.community_service.application.usecase.ConversationUseCase;
import vt.voyager.community_service.domain.exception.NotFoundException;
import vt.voyager.community_service.domain.port.ReceiptSignalPort;
import vt.voyager.community_service.domain.repository.ConversationRepository;
import vt.voyager.community_service.domain.value.ConversationId;
import vt.voyager.community_service.domain.value.UserId;

/** Receipt chỉ được báo sau câu lệnh ghi và chỉ khi con trỏ thật sự tiến. */
class ReceiptAfterWriteTest {
  private final ConversationRepository conversations = mock(ConversationRepository.class);
  private final ReceiptSignalPort receipts = mock(ReceiptSignalPort.class);
  private final ConversationUseCase useCase =
      new ConversationUseCase(conversations, null, null, null, null, receipts, null);
  private final UUID me = UUID.randomUUID();
  private final UUID id = UUID.randomUUID();
  private final ConversationId conversation = new ConversationId(id);

  @Test
  void theSignalFollowsTheWrite() {
    when(conversations.markRead(conversation, new UserId(me), 3)).thenReturn(true);

    useCase.markRead(me, id, 3);

    var order = inOrder(conversations, receipts);
    order.verify(conversations).markRead(conversation, new UserId(me), 3);
    order.verify(receipts).changed(id, new UserId(me));
  }

  @Test
  void noSignalWhenNothingMoves() {
    when(conversations.isMember(conversation, new UserId(me))).thenReturn(true);

    useCase.markRead(me, id, 3);
    when(conversations.isMember(conversation, new UserId(me))).thenReturn(false);
    assertThatThrownBy(() -> useCase.markRead(me, id, 3)).isInstanceOf(NotFoundException.class);

    verifyNoInteractions(receipts);
  }
}
