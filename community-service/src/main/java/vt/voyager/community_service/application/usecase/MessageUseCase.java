package vt.voyager.community_service.application.usecase;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.Draft;
import vt.voyager.community_service.application.dto.MessagePage;
import vt.voyager.community_service.application.dto.SendCheck;
import vt.voyager.community_service.application.dto.SentMessage;
import vt.voyager.community_service.application.port.inbound.MessagePort;
import vt.voyager.community_service.domain.aggregate.Conversation;
import vt.voyager.community_service.domain.event.MessageChanged;
import vt.voyager.community_service.domain.event.MessageCreated;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.exception.MessageLimitException;
import vt.voyager.community_service.domain.exception.NotFoundException;
import vt.voyager.community_service.domain.exception.NotMessageableException;
import vt.voyager.community_service.domain.port.EventPublisherPort;
import vt.voyager.community_service.domain.port.MessageablePort;
import vt.voyager.community_service.domain.port.ReceiptSignalPort;
import vt.voyager.community_service.domain.port.SendQuotaPort;
import vt.voyager.community_service.domain.port.UserDirectoryPort;
import vt.voyager.community_service.domain.repository.ConversationRepository;
import vt.voyager.community_service.domain.repository.MessageRepository;
import vt.voyager.community_service.domain.value.ConversationKind;
import vt.voyager.community_service.domain.value.Message;
import vt.voyager.community_service.domain.value.MessageKind;
import vt.voyager.community_service.domain.value.MessageText;
import vt.voyager.community_service.domain.value.MessageWindow;
import vt.voyager.community_service.domain.value.Person;
import vt.voyager.community_service.domain.value.Quote;
import vt.voyager.community_service.domain.value.UserId;

@RequiredArgsConstructor
public class MessageUseCase implements MessagePort {
  private final ConversationRepository conversations;
  private final MessageRepository messages;
  private final MessageablePort messageable;
  private final UserDirectoryPort directory;
  private final SendQuotaPort quota;
  private final EventPublisherPort events;
  private final ReceiptSignalPort receipts;
  private final Clock clock;

  @Override
  public SendCheck check(
      UUID me, UUID conversationId, UUID clientMessageId, String text, Long replyToSeq) {
    var sender = new UserId(me);
    var content = new MessageText(text);
    var conversation = conversationOf(sender, conversationId);
    // Tin đã lưu thì trả lại, không kiểm gì thêm: người gửi chỉ mất câu trả lời.
    var stored = messages.findSent(conversationId, sender, clientMessageId);
    if (stored.isPresent()) {
      return new SendCheck(stored.get(), null);
    }
    quota
        .take(sender, clock.instant())
        .ifPresent(
            retryAt -> {
              throw new MessageLimitException(retryAt);
            });
    if (conversation.kind() == ConversationKind.DIRECT
        && !messageable.between(sender, conversation.peerOf(sender)).allowed()) {
      throw new NotMessageableException();
    }
    return new SendCheck(
        null, new Draft(conversationId, sender, clientMessageId, content, replyToSeq));
  }

  @Override
  public SentMessage store(Draft draft) {
    // Trùng hoặc hở số và tin lặp khi gửi song song: khoá dòng conversations trước khi đọc last_seq
    // và kiểm clientMessageId; ràng buộc unique là lớp chặn cuối.
    var conversation =
        conversations.lock(draft.conversationId()).orElseThrow(NotFoundException::new);
    conversation.member(draft.sender());
    var stored =
        messages.findSent(draft.conversationId(), draft.sender(), draft.clientMessageId());
    if (stored.isPresent()) {
      return new SentMessage(stored.get(), false);
    }
    // Thu hồi cùng lúc với trả lời: kiểm tin gốc và đọc trích dẫn dưới cùng khoá với thu hồi.
    requireQuotable(draft);
    var message =
        new Message(
            conversation.nextSeq(),
            draft.sender(),
            draft.clientMessageId(),
            MessageKind.TEXT,
            draft.text().value(),
            // Cắt về độ chính xác của database, để lần đọc sau trả đúng giờ này.
            clock.instant().truncatedTo(ChronoUnit.MICROS),
            false,
            null);
    messages.add(draft.conversationId(), message, draft.replyToSeq());
    conversations.recordMessage(draft.conversationId(), message.seq(), message.sentAt());
    conversations.markSent(draft.conversationId(), draft.sender(), message.seq());
    events.publish(
        new MessageCreated(
            draft.conversationId(),
            message.seq(),
            recipients(conversation)));
    // Trích dẫn đọc từ tin gốc như mọi lần đọc khác, vẫn dưới khoá.
    return new SentMessage(
        draft.replyToSeq() == null
            ? message
            : messages.find(draft.conversationId(), message.seq()).orElseThrow(),
        true);
  }

  @Override
  public MessagePage page(
      UUID me, UUID conversationId, Long before, Long after, Long around, Integer size) {
    var window = MessageWindow.of(before, after, around, size);
    var reader = new UserId(me);
    var conversation = conversationOf(reader, conversationId);
    var items = messages.find(conversationId, window);
    long last = items.isEmpty() ? 0 : items.getLast().seq();
    if (last > conversation.member(reader).deliveredSeq()
        && conversations.markDelivered(conversationId, reader, last)) {
      receipts.changed(conversationId, reader);
    }
    // Người gửi của tin được trích dẫn có thể không có tin nào trong trang.
    var senders =
        items.stream()
            .flatMap(
                it ->
                    Stream.concat(
                        Stream.of(it.senderId()),
                        Stream.ofNullable(it.replyTo()).map(Quote::senderId)))
            .distinct()
            .toList();
    // Tin có thể tới giữa hai câu truy vấn, nên lastSeq không được nhỏ hơn tin vừa đọc.
    return new MessagePage(
        items,
        people(senders),
        Math.max(conversation.lastSeq(), last),
        conversations.unreadCount(reader));
  }

  @Override
  public Message get(UUID me, UUID conversationId, long seq) {
    requirePositive(seq);
    conversationOf(new UserId(me), conversationId);
    return messages.find(conversationId, seq).orElseThrow(NotFoundException::new);
  }

  @Override
  public void recall(UUID me, UUID conversationId, long seq) {
    requirePositive(seq);
    var user = new UserId(me);
    // Người ngoài bị từ chối ngay, không phải chờ và không giữ được khoá.
    conversationOf(user, conversationId);
    // Trả lời hoặc thu hồi lần hai cùng lúc (đọc trạng thái cũ, báo hai lần): khoá dòng
    // conversations như store rồi mới đọc tin; xét lại thành viên vì có thể vừa đổi.
    var conversation = conversations.lock(conversationId).orElseThrow(NotFoundException::new);
    conversation.member(user);
    var message = messages.find(conversationId, seq).orElseThrow(NotFoundException::new);
    message.requireRecallableBy(user);
    if (message.recalled()) {
      return;
    }
    messages.recall(conversationId, seq, clock.instant());
    events.publish(new MessageChanged(conversationId, seq, recipients(conversation)));
  }

  private void requireQuotable(Draft draft) {
    if (draft.replyToSeq() != null) {
      messages
          .find(draft.conversationId(), draft.replyToSeq())
          .filter(Message::quotable)
          .orElseThrow(() -> new InvalidFieldException("replyToSeq"));
    }
  }

  private static List<UUID> recipients(Conversation conversation) {
    return conversation.members().stream().map(it -> it.userId().value()).toList();
  }

  private static void requirePositive(long seq) {
    if (seq < 1) {
      throw new InvalidFieldException("seq");
    }
  }

  private Conversation conversationOf(UserId user, UUID id) {
    var conversation = conversations.find(id).orElseThrow(NotFoundException::new);
    conversation.member(user);
    return conversation;
  }

  private List<Person> people(List<UserId> ids) {
    var found = directory.find(ids);
    return ids.stream().map(it -> found.getOrDefault(it, Person.unknown(it))).toList();
  }
}
