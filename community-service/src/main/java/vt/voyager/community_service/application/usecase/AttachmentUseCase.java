package vt.voyager.community_service.application.usecase;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.Gallery;
import vt.voyager.community_service.application.dto.UploadSlot;
import vt.voyager.community_service.application.port.inbound.AttachmentPort;
import vt.voyager.community_service.domain.aggregate.Conversation;
import vt.voyager.community_service.domain.event.MediaDeleteRequested;
import vt.voyager.community_service.domain.event.MessageChanged;
import vt.voyager.community_service.domain.exception.NotFoundException;
import vt.voyager.community_service.domain.exception.NotMessageableException;
import vt.voyager.community_service.domain.port.EventPublisherPort;
import vt.voyager.community_service.domain.port.MessageablePort;
import vt.voyager.community_service.domain.port.ObjectStoragePort;
import vt.voyager.community_service.domain.repository.AttachmentRepository;
import vt.voyager.community_service.domain.repository.ConversationRepository;
import vt.voyager.community_service.domain.value.Attachment;
import vt.voyager.community_service.domain.value.AttachmentError;
import vt.voyager.community_service.domain.value.ConversationKind;
import vt.voyager.community_service.domain.value.GalleryCursor;
import vt.voyager.community_service.domain.value.GalleryWindow;
import vt.voyager.community_service.domain.value.MessageRef;
import vt.voyager.community_service.domain.value.NewFile;
import vt.voyager.community_service.domain.value.Upload;
import vt.voyager.community_service.domain.value.UserId;

@RequiredArgsConstructor
public class AttachmentUseCase implements AttachmentPort {
  private static final int BATCH = 500;

  private final ConversationRepository conversations;
  private final AttachmentRepository attachments;
  private final ObjectStoragePort storage;
  private final MessageablePort messageable;
  private final EventPublisherPort events;
  private final Clock clock;

  @Override
  public List<UploadSlot> requestUploads(UUID me, UUID conversationId, List<NewFile> files) {
    NewFile.requireAcceptable(files);
    var owner = new UserId(me);
    var conversation = conversationOf(owner, conversationId);
    if (conversation.kind() == ConversationKind.DIRECT
        && !messageable.between(owner, conversation.peerOf(owner)).allowed()) {
      throw new NotMessageableException();
    }
    var uploads =
        files.stream()
            .map(
                it -> {
                  var id = UUID.randomUUID();
                  return new Upload(id, "chat/" + id, it.contentType(), it.size());
                })
            .toList();
    var expiresAt = clock.instant().plus(NewFile.UPLOAD_LINK);
    // Hỏi kho trước khi ghi: kho ngừng thì không còn lại dòng nào.
    var urls = storage.presignUploads(uploads, NewFile.UPLOAD_LINK);
    attachments.add(conversationId, owner, uploads, clock.instant());
    var slots = new ArrayList<UploadSlot>();
    for (int i = 0; i < uploads.size(); i++) {
      slots.add(new UploadSlot(uploads.get(i).attachmentId(), urls.get(i), expiresAt));
    }
    return slots;
  }

  @Override
  public Gallery list(UUID me, UUID conversationId, GalleryCursor after, Integer size) {
    var window = GalleryWindow.of(after, size);
    conversationOf(new UserId(me), conversationId);
    // Lấy dư một dòng để biết còn trang sau.
    var found = attachments.gallery(conversationId, window, window.size() + 1);
    var page = found.stream().limit(window.size()).toList();
    var next =
        found.size() > window.size()
            ? new GalleryCursor(page.getLast().seq(), page.getLast().position())
            : null;
    return new Gallery(page, next);
  }

  @Override
  public void ready(
      UUID eventId,
      UUID attachmentId,
      UUID assetId,
      Integer width,
      Integer height,
      Integer durationMs) {
    if (!attachments.firstTime(eventId)) {
      return;
    }
    // Thu hồi hoặc job cùng lúc với kết quả (file mồ côi, hai kết cục): một UPDATE có điều kiện
    // trên dòng file; khoá dòng xếp thứ tự, ai tới sau thấy kết quả của người trước.
    var changed = attachments.complete(attachmentId, assetId, width, height, durationMs);
    if (changed.isPresent()) {
      announce(changed.get());
    } else if (!attachments.assetOf(attachmentId).map(assetId::equals).orElse(false)) {
      // Lạ, đã thu hồi hoặc đã thành lỗi: không ai còn dùng được file vừa tạo.
      events.publish(new MediaDeleteRequested(assetId));
    }
  }

  @Override
  public void failed(UUID eventId, UUID attachmentId, AttachmentError error) {
    if (attachments.firstTime(eventId)) {
      attachments.fail(attachmentId, error).ifPresent(this::announce);
    }
  }

  @Override
  public boolean cleanUp() {
    var before = clock.instant().minus(Attachment.GIVE_UP_AFTER);
    // Hai instance hoặc job chạy lại: mỗi lô khoá dòng của mình và bỏ qua dòng đang bị giữ.
    int removed = attachments.removeAbandoned(before, BATCH);
    var stuck = attachments.failStuck(before, BATCH);
    stuck.stream().distinct().forEach(this::announce);
    return removed == BATCH || stuck.size() == BATCH;
  }

  /** Nhóm có thể vừa bị xoá (người cuối rời): khi đó không còn ai để báo. */
  private void announce(MessageRef message) {
    conversations
        .find(message.conversationId())
        .ifPresent(
            conversation ->
                events.publish(
                    new MessageChanged(
                        message.conversationId(), message.seq(), conversation.memberIds())));
  }

  private Conversation conversationOf(UserId user, UUID id) {
    var conversation = conversations.find(id).orElseThrow(NotFoundException::new);
    conversation.member(user);
    return conversation;
  }
}
