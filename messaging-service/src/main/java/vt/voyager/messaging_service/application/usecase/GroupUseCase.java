package vt.voyager.messaging_service.application.usecase;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import vt.voyager.messaging_service.application.dto.CreatedGroup;
import vt.voyager.messaging_service.application.port.inbound.GroupPort;
import vt.voyager.messaging_service.domain.aggregate.Conversation;
import vt.voyager.messaging_service.domain.aggregate.Message;
import vt.voyager.messaging_service.domain.event.ConversationChanged;
import vt.voyager.messaging_service.domain.event.ConversationRemoved;
import vt.voyager.messaging_service.domain.event.MediaDeleteRequested;
import vt.voyager.messaging_service.domain.event.MessageCreated;
import vt.voyager.messaging_service.domain.exception.NotFoundException;
import vt.voyager.messaging_service.domain.exception.NotMessageableException;
import vt.voyager.messaging_service.domain.port.EventPublisherPort;
import vt.voyager.messaging_service.domain.port.MessageablePort;
import vt.voyager.messaging_service.domain.repository.AttachmentRepository;
import vt.voyager.messaging_service.domain.repository.ConversationRepository;
import vt.voyager.messaging_service.domain.repository.MessageRepository;
import vt.voyager.messaging_service.domain.value.ConversationId;
import vt.voyager.messaging_service.domain.value.GroupName;
import vt.voyager.messaging_service.domain.value.SystemLine;
import vt.voyager.messaging_service.domain.value.UserId;

@RequiredArgsConstructor
public class GroupUseCase implements GroupPort {
  private final ConversationRepository conversations;
  private final MessageRepository messages;
  private final AttachmentRepository attachments;
  private final MessageablePort messageable;
  private final EventPublisherPort events;
  private final Clock clock;

  @Override
  public Optional<UUID> existing(
      UUID me, UUID clientRequestId, String name, List<UUID> memberIds) {
    var creator = new UserId(me);
    new GroupName(name);
    var founders = Conversation.founders(creator, memberIds);
    var found = conversations.findGroup(creator, clientRequestId);
    if (found.isPresent()) {
      conversationOf(creator, found.get());
    } else {
      requireMessageable(creator, founders);
    }
    return found.map(ConversationId::value);
  }

  @Override
  public CreatedGroup create(UUID me, UUID clientRequestId, String name, List<UUID> memberIds) {
    var creator = new UserId(me);
    var groupName = new GroupName(name);
    var founders = Conversation.founders(creator, memberIds);
    var group =
        Conversation.group(
            new ConversationId(UUID.randomUUID()),
            groupName,
            creator,
            founders,
            clock.instant());
    // Nhóm sinh ra đã có System line đầu tiên.
    var line =
        group.writeLine(creator, SystemLine.created(founders, groupName.value()), now());
    // Cùng một yêu cầu gửi song song (hai nhóm): unique (created_by, client_request_id), không "kiểm
    // rồi mới thêm".
    if (!conversations.add(group, creator, clientRequestId)) {
      var other = conversations.findGroup(creator, clientRequestId).orElseThrow();
      conversationOf(creator, other);
      return new CreatedGroup(other.value(), false);
    }
    messages.add(line);
    announce(group, line, List.of());
    return new CreatedGroup(group.id().value(), true);
  }

  @Override
  public void rename(UUID me, UUID conversationId, String name, long version) {
    var newName = new GroupName(name);
    var actor = new UserId(me);
    // Hai tab đổi tên cùng lúc (lost update): khoá dòng conversations rồi mới so version.
    var group = locked(actor, new ConversationId(conversationId));
    if (!group.rename(actor, newName, version)) {
      return;
    }
    store(group, actor, SystemLine.renamed(newName.value()), List.of());
  }

  @Override
  public void checkAdd(UUID me, UUID conversationId, List<UUID> userIds) {
    var newcomers = Conversation.newcomers(userIds);
    var actor = new UserId(me);
    conversationOf(actor, new ConversationId(conversationId)).requireRoomFor(newcomers);
    requireMessageable(actor, newcomers);
  }

  @Override
  public void add(UUID me, UUID conversationId, List<UUID> userIds) {
    var newcomers = Conversation.newcomers(userIds);
    var actor = new UserId(me);
    // Hai người cùng thêm vào chỗ cuối, hoặc cùng thêm một người (write skew): khoá dòng
    // conversations rồi mới đếm.
    var group = locked(actor, new ConversationId(conversationId));
    group.add(actor, newcomers, clock.instant());
    store(group, actor, SystemLine.added(newcomers), List.of());
  }

  @Override
  public void remove(UUID me, UUID conversationId, UUID user) {
    var actor = new UserId(me);
    var target = new UserId(user);
    // Group admin và người kế tiếp cùng rời, gửi tin trong lúc bị xoá, thêm người trong lúc người
    // cuối rời (nhóm không admin, thành viên của nhóm đã xoá): cùng khoá, chọn người thay trong số
    // còn lại.
    var group = locked(actor, new ConversationId(conversationId));
    var successor = group.remove(actor, target);
    if (group.members().isEmpty()) {
      dissolve(group.id(), actor);
      return;
    }
    var line =
        actor.equals(target)
            ? SystemLine.left(successor.orElse(null))
            : SystemLine.removed(target);
    store(group, actor, line, List.of(target));
  }

  /** Người cuối rời: không còn ai đọc nên xoá thật, kể cả file. */
  private void dissolve(ConversationId id, UserId last) {
    // Kết quả xử lý file tới cùng lúc: xoá file trước, lấy assetId trong cùng câu lệnh; kết quả tới
    // sau không còn dòng nào và tự xin xoá.
    attachments
        .removeAll(id)
        .forEach(asset -> events.publish(new MediaDeleteRequested(asset)));
    messages.removeAll(id);
    conversations.remove(id);
    events.publish(new ConversationChanged(id.value(), List.of(last.value())));
    events.publish(new ConversationRemoved(id.value()));
  }

  /**
   * Ghi thay đổi của nhóm cùng System line của nó, gọi khi dòng conversations đang bị khoá. {@code
   * gone} là người không còn trong nhóm, vẫn cần biết để tải lại.
   */
  private void store(Conversation group, UserId actor, SystemLine line, List<UserId> gone) {
    var message = group.writeLine(actor, line, now());
    messages.add(message);
    conversations.save(group);
    announce(group, message, gone);
  }

  private void announce(Conversation group, Message line, List<UserId> gone) {
    var id = group.id().value();
    var members = group.memberIds();
    events.publish(new MessageCreated(id, line.id().seq(), members));
    events.publish(
        new ConversationChanged(
            id, Stream.concat(members.stream(), gone.stream().map(UserId::value)).toList()));
  }

  private Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.MILLIS);
  }

  /** Hỏi user-service trước khi khoá: không gọi mạng khi đang giữ khoá. */
  private void requireMessageable(UserId me, List<UserId> others) {
    var refused = messageable.refused(me, others);
    if (!refused.isEmpty()) {
      throw new NotMessageableException(ids(refused.stream()));
    }
  }

  private Conversation conversationOf(UserId user, ConversationId id) {
    var conversation = conversations.find(id).orElseThrow(NotFoundException::new);
    conversation.member(user);
    return conversation;
  }

  /** Người ngoài bị từ chối trước khi giữ khoá; khoá xong xét lại vì có thể vừa đổi. */
  private Conversation locked(UserId user, ConversationId id) {
    conversationOf(user, id);
    var conversation = conversations.lock(id).orElseThrow(NotFoundException::new);
    conversation.member(user);
    return conversation;
  }

  private static List<UUID> ids(Stream<UserId> users) {
    return users.map(UserId::value).toList();
  }
}
