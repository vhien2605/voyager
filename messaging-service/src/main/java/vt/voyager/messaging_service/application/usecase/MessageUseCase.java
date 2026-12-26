package vt.voyager.messaging_service.application.usecase;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import vt.voyager.messaging_service.application.dto.Draft;
import vt.voyager.messaging_service.application.dto.MessagePage;
import vt.voyager.messaging_service.application.dto.MessageView;
import vt.voyager.messaging_service.application.dto.Quote;
import vt.voyager.messaging_service.application.dto.SendCheck;
import vt.voyager.messaging_service.application.dto.SentMessage;
import vt.voyager.messaging_service.application.port.inbound.MessagePort;
import vt.voyager.messaging_service.application.port.outbound.ConversationQueryPort;
import vt.voyager.messaging_service.application.port.outbound.MessageQueryPort;
import vt.voyager.messaging_service.domain.aggregate.Attachment;
import vt.voyager.messaging_service.domain.aggregate.Conversation;
import vt.voyager.messaging_service.domain.aggregate.Message;
import vt.voyager.messaging_service.domain.event.ImageRequested;
import vt.voyager.messaging_service.domain.event.MediaDeleteRequested;
import vt.voyager.messaging_service.domain.event.MessageChanged;
import vt.voyager.messaging_service.domain.event.MessageCreated;
import vt.voyager.messaging_service.domain.event.VideoRequested;
import vt.voyager.messaging_service.domain.exception.InvalidFieldException;
import vt.voyager.messaging_service.domain.exception.MessageLimitException;
import vt.voyager.messaging_service.domain.exception.NotFoundException;
import vt.voyager.messaging_service.domain.exception.NotMessageableException;
import vt.voyager.messaging_service.domain.exception.UploadMissingException;
import vt.voyager.messaging_service.domain.port.EventPublisherPort;
import vt.voyager.messaging_service.domain.port.MessageablePort;
import vt.voyager.messaging_service.domain.port.ObjectStoragePort;
import vt.voyager.messaging_service.domain.port.ReceiptSignalPort;
import vt.voyager.messaging_service.domain.port.SharedPostPort;
import vt.voyager.messaging_service.domain.port.ActionQuotaPort;
import vt.voyager.messaging_service.domain.port.UserDirectoryPort;
import vt.voyager.messaging_service.domain.repository.AttachmentRepository;
import vt.voyager.messaging_service.domain.repository.ConversationRepository;
import vt.voyager.messaging_service.domain.repository.MessageRepository;
import vt.voyager.messaging_service.domain.repository.VideoQuotaRepository;
import vt.voyager.messaging_service.domain.value.ActionLimit;
import vt.voyager.messaging_service.domain.value.AttachmentId;
import vt.voyager.messaging_service.domain.value.AttachmentKind;
import vt.voyager.messaging_service.domain.value.ConversationId;
import vt.voyager.messaging_service.domain.value.ConversationKind;
import vt.voyager.messaging_service.domain.value.MessageId;
import vt.voyager.messaging_service.domain.value.MessageText;
import vt.voyager.messaging_service.domain.value.MessageWindow;
import vt.voyager.messaging_service.domain.value.Person;
import vt.voyager.messaging_service.domain.value.SystemLine;
import vt.voyager.messaging_service.domain.value.UserId;

@RequiredArgsConstructor
public class MessageUseCase implements MessagePort {
  private final ConversationRepository conversations;
  private final ConversationQueryPort conversationQuery;
  private final MessageRepository messages;
  private final MessageQueryPort messageQuery;
  private final MessageablePort messageable;
  private final UserDirectoryPort directory;
  private final ActionQuotaPort quota;
  private final EventPublisherPort events;
  private final ReceiptSignalPort receipts;
  private final AttachmentRepository attachments;
  private final ObjectStoragePort storage;
  private final VideoQuotaRepository videos;
  private final SharedPostPort shares;
  private final Clock clock;

  @Override
  public SendCheck check(
      UUID me,
      UUID conversationId,
      UUID clientMessageId,
      String text,
      Long replyToSeq,
      List<UUID> attachmentIds,
      UUID sharedPostId) {
    var sender = new UserId(me);
    var files = attachmentIds == null ? List.<UUID>of() : attachmentIds;
    Attachment.requireSendable(files);
    refuseFilesWithPost(sharedPostId, files);
    var content = MessageText.bodyOf(text, !files.isEmpty() || sharedPostId != null);
    var id = new ConversationId(conversationId);
    var conversation = conversationOf(sender, id);
    // Tin đã lưu thì trả lại, không kiểm gì thêm: người gửi chỉ mất câu trả lời.
    var stored = messageQuery.findSent(id, sender, clientMessageId);
    if (stored.isPresent()) {
      return new SendCheck(stored.get(), null);
    }
    quota.take(ActionLimit.MESSAGE, sender, clock.instant())
        .ifPresent(
            retryAt -> {
              throw new MessageLimitException(retryAt);
            });
    if (conversation.kind() == ConversationKind.DIRECT
        && !messageable.between(sender, conversation.peerOf(sender)).allowed()) {
      throw new NotMessageableException();
    }
    // Sau quyền của chat: ai không gửi được vào đây thì không dò được bài.
    var post = sharedPostId == null ? null : shares.originalToSend(sender, sharedPostId);
    var video = requireUploaded(id, sender, files);
    return new SendCheck(
        null,
        new Draft(
            conversationId, sender, clientMessageId, content, replyToSeq, files, video, post));
  }

  @Override
  public SentMessage store(Draft draft) {
    // Gửi ở sát mốc 1 giờ trong khi xin thêm thành 21 lượt: tin có video khoá người như lúc xin,
    // trước khoá cuộc trò chuyện (thứ tự cố định nên không deadlock).
    var quotaOfSender = draft.video() ? videos.lock(draft.sender()) : null;
    // Trùng hoặc hở số và tin lặp khi gửi song song: khoá dòng conversations trước khi đọc last_seq
    // và kiểm clientMessageId; ràng buộc unique là lớp chặn cuối.
    var id = new ConversationId(draft.conversationId());
    var conversation = conversations.lock(id).orElseThrow(NotFoundException::new);
    conversation.member(draft.sender());
    var stored = messageQuery.findSent(id, draft.sender(), draft.clientMessageId());
    if (stored.isPresent()) {
      return new SentMessage(stored.get(), false);
    }
    // Thu hồi cùng lúc với trả lời: kiểm tin gốc và đọc trích dẫn dưới cùng khoá với thu hồi.
    requireQuotable(id, draft.replyToSeq());
    var message =
        conversation.write(
            draft.sender(),
            draft.clientMessageId(),
            draft.text(),
            draft.replyToSeq(),
            // Cắt về độ chính xác của database, để lần đọc sau trả đúng giờ này.
            draft.sharedPostId(),
            clock.instant().truncatedTo(ChronoUnit.MILLIS));
    attach(draft, message.id());
    if (draft.video()) {
      // Lượt đã đọc dưới khoá người ở đầu giao dịch nên không ai đổi chen vào.
      quotaOfSender.markSent(
          new AttachmentId(draft.attachmentIds().getFirst()), message.sentAt());
      videos.save(quotaOfSender);
    }
    // Đang giữ khoá dòng conversations nên số tin và last_seq không bị ghi chen.
    messages.add(message);
    conversations.save(conversation);
    events.publish(
        new MessageCreated(
            draft.conversationId(), message.id().seq(), conversation.memberIds()));
    // Trích dẫn và file đọc lại như mọi lần đọc khác, vẫn dưới khoá.
    return new SentMessage(
        draft.replyToSeq() == null && draft.attachmentIds().isEmpty()
            ? MessageView.of(message)
            : messageQuery.find(message.id()).orElseThrow(),
        true);
  }

  @Override
  public MessagePage page(
      UUID me, UUID conversationId, Long before, Long after, Long around, Integer size) {
    var window = MessageWindow.of(before, after, around, size);
    var reader = new UserId(me);
    var id = new ConversationId(conversationId);
    var conversation = conversationOf(reader, id);
    var items = messageQuery.find(id, window);
    long last = items.isEmpty() ? 0 : items.getLast().seq();
    if (last > conversation.member(reader).deliveredSeq()
        && conversations.markDelivered(id, reader, last)) {
      receipts.changed(conversationId, reader);
    }
    // Người được trích dẫn hay được nói tới trong System line có thể không có tin nào trong trang.
    var senders =
        items.stream()
            .flatMap(
                it ->
                    Stream.of(
                            Stream.of(it.senderId()),
                            Stream.ofNullable(it.replyTo()).map(Quote::senderId),
                            Stream.ofNullable(it.system()).flatMap(SystemLine::people))
                        .flatMap(Function.identity()))
            .distinct()
            .toList();
    // Tin có thể tới giữa hai câu truy vấn, nên lastSeq không được nhỏ hơn tin vừa đọc.
    return new MessagePage(
        items,
        people(senders),
        Math.max(conversation.lastSeq(), last),
        conversationQuery.unreadCount(reader));
  }

  @Override
  public MessageView get(UUID me, UUID conversationId, long seq) {
    requirePositive(seq);
    var id = new ConversationId(conversationId);
    conversationOf(new UserId(me), id);
    return messageQuery.find(new MessageId(id, seq)).orElseThrow(NotFoundException::new);
  }

  @Override
  public void recall(UUID me, UUID conversationId, long seq) {
    requirePositive(seq);
    var user = new UserId(me);
    // Người ngoài bị từ chối ngay, không phải chờ và không giữ được khoá.
    var id = new ConversationId(conversationId);
    conversationOf(user, id);
    // Trả lời hoặc thu hồi lần hai cùng lúc (đọc trạng thái cũ, báo hai lần): khoá dòng
    // conversations như store rồi mới đọc tin; xét lại thành viên vì có thể vừa đổi.
    var conversation = conversations.lock(id).orElseThrow(NotFoundException::new);
    conversation.member(user);
    var message =
        messages.find(new MessageId(id, seq)).orElseThrow(NotFoundException::new);
    if (!message.recallBy(user, clock.instant())) {
      return;
    }
    messages.save(message);
    // Kết quả xử lý ghi cùng lúc (mất assetId, file mồ côi): xoá và lấy assetId trong một câu lệnh,
    // khoá dòng file xếp thứ tự; file chưa có kết quả thì kết quả tới sau tự xin xoá.
    attachments
        .removeOf(message.id())
        .forEach(asset -> events.publish(new MediaDeleteRequested(asset)));
    events.publish(new MessageChanged(conversationId, seq, conversation.memberIds()));
  }

  /**
   * Kiểm loại và hỏi kho, ngoài giao dịch; trả {@code true} khi tin mang video. Id không còn dùng
   * được thì không hỏi: lúc ghi sẽ bị từ chối.
   */
  private boolean requireUploaded(ConversationId conversation, UserId sender, List<UUID> ids) {
    if (ids.isEmpty()) {
      return false;
    }
    var now = clock.instant();
    var mine =
        attachments.find(sender, attachmentIds(ids)).stream()
            .filter(it -> it.sendable(conversation, sender, now))
            .collect(Collectors.toMap(it -> it.id().value(), Function.identity()));
    var kinds =
        ids.stream().filter(mine::containsKey).map(it -> mine.get(it).kind()).toList();
    if (!AttachmentKind.fitOneMessage(kinds)) {
      throw new InvalidFieldException("attachmentIds");
    }
    var missing =
        ids.stream()
            .filter(mine::containsKey)
            .filter(it -> !storage.hasUpload(mine.get(it).objectKey()))
            .toList();
    if (!missing.isEmpty()) {
      throw new UploadMissingException(missing);
    }
    return kinds.contains(AttachmentKind.VIDEO);
  }

  private void attach(Draft draft, MessageId message) {
    var ids = draft.attachmentIds();
    if (ids.isEmpty()) {
      return;
    }
    // Hai tin cùng dùng một file, file quá hạn (lost update): khoá các dòng file rồi mới xét trạng
    // thái; thiếu hay không gửi được một file thì cả giao dịch rollback, không hở số.
    var locked =
        attachments.lock(draft.sender(), attachmentIds(ids)).stream()
            .collect(Collectors.toMap(it -> it.id().value(), Function.identity()));
    if (locked.size() != ids.size()) {
      throw new InvalidFieldException("attachmentIds");
    }
    var now = clock.instant();
    var files = ids.stream().map(locked::get).toList();
    int position = 1;
    for (var file : files) {
      file.sendIn(message, draft.sender(), position++, now);
    }
    attachments.save(files);
    var owner = draft.sender().value();
    files.forEach(
        it ->
            events.publish(
                it.kind() == AttachmentKind.VIDEO
                    ? new VideoRequested(it.id().value(), owner, it.objectKey())
                    : new ImageRequested(it.id().value(), owner, it.objectKey())));
  }

  /** Tin mang bài viết không mang file. */
  private static void refuseFilesWithPost(UUID sharedPostId, List<UUID> attachmentIds) {
    if (sharedPostId != null && attachmentIds != null && !attachmentIds.isEmpty()) {
      throw new InvalidFieldException("attachmentIds");
    }
  }

  private void requireQuotable(ConversationId conversation, Long replyToSeq) {
    if (replyToSeq != null) {
      messages
          .find(new MessageId(conversation, replyToSeq))
          .filter(Message::quotable)
          .orElseThrow(() -> new InvalidFieldException("replyToSeq"));
    }
  }

  private static List<AttachmentId> attachmentIds(List<UUID> ids) {
    return ids.stream().map(AttachmentId::new).toList();
  }

  private static void requirePositive(long seq) {
    if (seq < 1) {
      throw new InvalidFieldException("seq");
    }
  }

  private Conversation conversationOf(UserId user, ConversationId id) {
    var conversation = conversations.find(id).orElseThrow(NotFoundException::new);
    conversation.member(user);
    return conversation;
  }

  private List<Person> people(List<UserId> ids) {
    var found = directory.find(ids);
    return ids.stream().map(it -> found.getOrDefault(it, Person.unknown(it))).toList();
  }
}
