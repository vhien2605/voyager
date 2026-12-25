package vt.voyager.community_service.application.usecase;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.ConversationList;
import vt.voyager.community_service.application.dto.ConversationSummary;
import vt.voyager.community_service.application.dto.ConversationView;
import vt.voyager.community_service.application.port.inbound.ConversationPort;
import vt.voyager.community_service.application.port.outbound.ConversationQueryPort;
import vt.voyager.community_service.domain.aggregate.Conversation;
import vt.voyager.community_service.domain.aggregate.Member;
import vt.voyager.community_service.domain.event.ConversationChanged;
import vt.voyager.community_service.domain.exception.DependencyUnavailableException;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.exception.NotFoundException;
import vt.voyager.community_service.domain.exception.NotMessageableException;
import vt.voyager.community_service.domain.port.EventPublisherPort;
import vt.voyager.community_service.domain.port.MessageablePort;
import vt.voyager.community_service.domain.port.ReceiptSignalPort;
import vt.voyager.community_service.domain.port.UserDirectoryPort;
import vt.voyager.community_service.domain.repository.ConversationRepository;
import vt.voyager.community_service.domain.value.ConversationId;
import vt.voyager.community_service.domain.value.ConversationKind;
import vt.voyager.community_service.domain.value.ListWindow;
import vt.voyager.community_service.domain.value.Messageable;
import vt.voyager.community_service.domain.value.PageCursor;
import vt.voyager.community_service.domain.value.Person;
import vt.voyager.community_service.domain.value.SystemLine;
import vt.voyager.community_service.domain.value.UserId;

@RequiredArgsConstructor
public class ConversationUseCase implements ConversationPort {
  private final ConversationRepository conversations;
  private final ConversationQueryPort conversationQuery;
  private final MessageablePort messageable;
  private final UserDirectoryPort directory;
  private final EventPublisherPort events;
  private final ReceiptSignalPort receipts;
  private final Clock clock;

  @Override
  public Optional<UUID> existingDirect(UUID me, UUID other) {
    var mine = new UserId(me);
    var theirs = new UserId(other);
    Conversation.requireTwoPeople(mine, theirs);
    var existing = conversations.findDirect(mine, theirs);
    if (existing.isEmpty() && !messageable.between(mine, theirs).allowed()) {
      throw new NotMessageableException();
    }
    return existing.map(ConversationId::value);
  }

  @Override
  public UUID createDirect(UUID me, UUID other) {
    var id = new ConversationId(UUID.randomUUID());
    return conversations
        .add(Conversation.direct(id, new UserId(me), new UserId(other), clock.instant()))
        .value();
  }

  @Override
  public ConversationView view(UUID me, UUID id) {
    var mine = new UserId(me);
    var conversation =
        conversations.find(new ConversationId(id)).orElseThrow(NotFoundException::new);
    boolean muted = conversation.member(mine).muted();
    // Không hỏi được thì để ô soạn mở: lúc gửi mới quyết.
    var answer = new Messageable(true, false);
    if (conversation.kind() == ConversationKind.DIRECT) {
      try {
        answer = messageable.between(mine, conversation.peerOf(mine));
      } catch (DependencyUnavailableException ignored) {
        // Giữ câu trả lời mặc định ở trên.
      }
    }
    var ids = conversation.members().stream().map(Member::userId).toList();
    var found = directory.find(ids);
    Map<UserId, Person> people =
        ids.stream()
            .collect(
                Collectors.toMap(it -> it, it -> found.getOrDefault(it, Person.unknown(it))));
    return new ConversationView(
        conversation, people, answer.allowed(), answer.blockedByMe(), muted);
  }

  @Override
  public ConversationList list(UUID me, PageCursor after, Integer size) {
    var window = ListWindow.of(after, size);
    var reader = new UserId(me);
    // Lấy dư một dòng để biết còn trang sau.
    var found = conversationQuery.summaries(reader, window.after(), window.size() + 1);
    var page = found.stream().limit(window.size()).toList();
    // Đã nhận tới đúng số vừa trả, không phải last_seq lúc ghi: tin có thể tới ở giữa.
    var moved =
        page.stream()
            .filter(it -> it.lastMessage().seq() > it.deliveredSeq())
            .collect(
                Collectors.toMap(
                    it -> new ConversationId(it.id()), it -> it.lastMessage().seq()));
    if (!moved.isEmpty()) {
      conversations
          .markDelivered(reader, moved)
          .forEach(id -> receipts.changed(id.value(), reader));
    }
    // Nhóm không có peer: cần người gửi tin cuối, những người trong System line và faces.
    var inGroups =
        page.stream()
            .filter(it -> it.kind() == ConversationKind.GROUP)
            .flatMap(
                it ->
                    Stream.of(
                            Stream.of(it.lastMessage().senderId()),
                            Stream.ofNullable(it.lastMessage().system())
                                .flatMap(SystemLine::people),
                            it.faces().stream())
                        .flatMap(Function.identity()))
            .distinct()
            .toList();
    var names =
        directory.find(
            Stream.concat(
                    page.stream().map(ConversationSummary::peer).filter(Objects::nonNull),
                    inGroups.stream())
                .distinct()
                .toList());
    var items =
        page.stream()
            .map(
                it ->
                    new ConversationList.Item(
                        it,
                        it.peer() == null
                            ? null
                            : names.getOrDefault(it.peer(), Person.unknown(it.peer()))))
            .toList();
    return new ConversationList(
        items,
        inGroups.stream().map(it -> names.getOrDefault(it, Person.unknown(it))).toList(),
        found.size() > window.size() ? page.getLast().cursor() : null);
  }

  @Override
  public int unreadCount(UUID me) {
    return conversationQuery.unreadCount(new UserId(me));
  }

  @Override
  public void markRead(UUID me, UUID id, long seq) {
    if (seq < 1) {
      throw new InvalidFieldException("seq");
    }
    var reader = new UserId(me);
    var conversation = new ConversationId(id);
    if (conversations.markRead(conversation, reader, seq)) {
      receipts.changed(id, reader);
    } else if (!conversations.isMember(conversation, reader)) {
      throw new NotFoundException();
    }
  }

  @Override
  public void mute(UUID me, UUID id, boolean muted) {
    var mine = new UserId(me);
    var conversation = new ConversationId(id);
    if (conversations.mute(conversation, mine, muted)) {
      events.publish(new ConversationChanged(id, List.of(me)));
    } else if (!conversations.isMember(conversation, mine)) {
      throw new NotFoundException();
    }
  }
}
