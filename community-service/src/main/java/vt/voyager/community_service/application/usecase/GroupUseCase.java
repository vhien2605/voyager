package vt.voyager.community_service.application.usecase;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.CreatedGroup;
import vt.voyager.community_service.application.port.inbound.GroupPort;
import vt.voyager.community_service.domain.aggregate.Conversation;
import vt.voyager.community_service.domain.event.ConversationChanged;
import vt.voyager.community_service.domain.event.MediaDeleteRequested;
import vt.voyager.community_service.domain.event.MessageCreated;
import vt.voyager.community_service.domain.exception.NotFoundException;
import vt.voyager.community_service.domain.exception.NotMessageableException;
import vt.voyager.community_service.domain.port.EventPublisherPort;
import vt.voyager.community_service.domain.port.MessageablePort;
import vt.voyager.community_service.domain.repository.AttachmentRepository;
import vt.voyager.community_service.domain.repository.ConversationRepository;
import vt.voyager.community_service.domain.repository.MessageRepository;
import vt.voyager.community_service.domain.value.GroupName;
import vt.voyager.community_service.domain.value.Message;
import vt.voyager.community_service.domain.value.MessageKind;
import vt.voyager.community_service.domain.value.SystemLine;
import vt.voyager.community_service.domain.value.UserId;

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
    return found;
  }

  @Override
  public CreatedGroup create(UUID me, UUID clientRequestId, String name, List<UUID> memberIds) {
    var creator = new UserId(me);
    var groupName = new GroupName(name).value();
    var founders = Conversation.founders(creator, memberIds);
    var id = UUID.randomUUID();
    var now = clock.instant();
    // Cùng một yêu cầu gửi song song (hai nhóm): unique (created_by, client_request_id), không "kiểm
    // rồi mới thêm".
    if (!conversations.createGroup(id, groupName, creator, clientRequestId, now)) {
      var other = conversations.findGroup(creator, clientRequestId).orElseThrow();
      conversationOf(creator, other);
      return new CreatedGroup(other, false);
    }
    var everyone = Stream.concat(Stream.of(creator), founders.stream()).toList();
    conversations.addMembers(id, everyone, 1, now);
    conversations.promote(id, creator);
    writeLine(id, 1, creator, SystemLine.created(founders, groupName), everyone, List.of());
    return new CreatedGroup(id, true);
  }

  @Override
  public void rename(UUID me, UUID conversationId, String name, long version) {
    var newName = new GroupName(name).value();
    var actor = new UserId(me);
    // Hai tab đổi tên cùng lúc (lost update): khoá dòng conversations rồi mới so version.
    var group = locked(actor, conversationId);
    group.requireRenameBy(actor, version);
    if (newName.equals(group.name())) {
      return;
    }
    conversations.rename(conversationId, newName);
    writeLine(
        conversationId,
        group.nextSeq(),
        actor,
        SystemLine.renamed(newName),
        users(group),
        List.of());
  }

  @Override
  public void checkAdd(UUID me, UUID conversationId, List<UUID> userIds) {
    var newcomers = Conversation.newcomers(userIds);
    var actor = new UserId(me);
    conversationOf(actor, conversationId).requireRoomFor(newcomers);
    requireMessageable(actor, newcomers);
  }

  @Override
  public void add(UUID me, UUID conversationId, List<UUID> userIds) {
    var newcomers = Conversation.newcomers(userIds);
    var actor = new UserId(me);
    // Hai người cùng thêm vào chỗ cuối, hoặc cùng thêm một người (write skew): khoá dòng
    // conversations rồi mới đếm.
    var group = locked(actor, conversationId);
    group.requireRoomFor(newcomers);
    long seq = group.nextSeq();
    conversations.addMembers(conversationId, newcomers, seq, clock.instant());
    var members = Stream.concat(users(group).stream(), newcomers.stream()).toList();
    writeLine(conversationId, seq, actor, SystemLine.added(newcomers), members, List.of());
  }

  @Override
  public void remove(UUID me, UUID conversationId, UUID user) {
    var actor = new UserId(me);
    var target = new UserId(user);
    // Group admin và người kế tiếp cùng rời, gửi tin trong lúc bị xoá, thêm người trong lúc người
    // cuối rời (nhóm không admin, thành viên của nhóm đã xoá): cùng khoá, chọn người thay trong số
    // còn lại.
    var group = locked(actor, conversationId);
    group.requireRemovableBy(actor, target);
    var successor = group.successorOf(target);
    var remaining = users(group).stream().filter(it -> !it.equals(target)).toList();
    conversations.removeMember(conversationId, target);
    if (remaining.isEmpty()) {
      dissolve(conversationId, actor);
      return;
    }
    successor.ifPresent(it -> conversations.promote(conversationId, it));
    var line =
        actor.equals(target)
            ? SystemLine.left(successor.orElse(null))
            : SystemLine.removed(target);
    writeLine(conversationId, group.nextSeq(), actor, line, remaining, List.of(target));
  }

  /** Người cuối rời: không còn ai đọc nên xoá thật, kể cả file. */
  private void dissolve(UUID conversationId, UserId last) {
    // Kết quả xử lý file tới cùng lúc: xoá file trước, lấy assetId trong cùng câu lệnh; kết quả tới
    // sau không còn dòng nào và tự xin xoá.
    attachments
        .removeAll(conversationId)
        .forEach(asset -> events.publish(new MediaDeleteRequested(asset)));
    messages.removeAll(conversationId);
    conversations.delete(conversationId);
    events.publish(new ConversationChanged(conversationId, List.of(last.value())));
  }

  /**
   * Chỗ duy nhất ghi System line, gọi khi dòng conversations đang bị khoá (hoặc vừa tạo). {@code
   * gone} là người không còn trong nhóm, vẫn cần biết để tải lại.
   */
  private void writeLine(
      UUID conversationId,
      long seq,
      UserId actor,
      SystemLine line,
      List<UserId> members,
      List<UserId> gone) {
    var at = clock.instant().truncatedTo(ChronoUnit.MICROS);
    messages.add(
        conversationId,
        new Message(
            seq,
            actor,
            UUID.randomUUID(),
            MessageKind.SYSTEM,
            "",
            at,
            false,
            null,
            List.of(),
            line),
        null);
    conversations.recordMessage(conversationId, seq, at);
    // Người vừa rời không còn dòng thành viên nên không có con trỏ nào đổi.
    conversations.markSent(conversationId, actor, seq);
    events.publish(new MessageCreated(conversationId, seq, ids(members.stream())));
    events.publish(
        new ConversationChanged(
            conversationId, ids(Stream.concat(members.stream(), gone.stream()))));
  }

  /** Hỏi user-service trước khi khoá: không gọi mạng khi đang giữ khoá. */
  private void requireMessageable(UserId me, List<UserId> others) {
    var refused = messageable.refused(me, others);
    if (!refused.isEmpty()) {
      throw new NotMessageableException(ids(refused.stream()));
    }
  }

  private Conversation conversationOf(UserId user, UUID id) {
    var conversation = conversations.find(id).orElseThrow(NotFoundException::new);
    conversation.member(user);
    return conversation;
  }

  /** Người ngoài bị từ chối trước khi giữ khoá; khoá xong xét lại vì có thể vừa đổi. */
  private Conversation locked(UserId user, UUID id) {
    conversationOf(user, id);
    var conversation = conversations.lock(id).orElseThrow(NotFoundException::new);
    conversation.member(user);
    return conversation;
  }

  private static List<UserId> users(Conversation conversation) {
    return conversation.memberIds().stream().map(UserId::new).toList();
  }

  private static List<UUID> ids(Stream<UserId> users) {
    return users.map(UserId::value).toList();
  }
}
