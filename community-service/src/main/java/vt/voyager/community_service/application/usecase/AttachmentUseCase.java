package vt.voyager.community_service.application.usecase;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.Gallery;
import vt.voyager.community_service.application.dto.UploadBatch;
import vt.voyager.community_service.application.dto.UploadSlot;
import vt.voyager.community_service.application.port.inbound.AttachmentPort;
import vt.voyager.community_service.application.port.outbound.AttachmentQueryPort;
import vt.voyager.community_service.domain.aggregate.Attachment;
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
import vt.voyager.community_service.domain.repository.VideoQuotaRepository;
import vt.voyager.community_service.domain.value.AttachmentError;
import vt.voyager.community_service.domain.value.AttachmentId;
import vt.voyager.community_service.domain.value.AttachmentKind;
import vt.voyager.community_service.domain.value.ConversationId;
import vt.voyager.community_service.domain.value.ConversationKind;
import vt.voyager.community_service.domain.value.GalleryCursor;
import vt.voyager.community_service.domain.value.GalleryWindow;
import vt.voyager.community_service.domain.value.MessageId;
import vt.voyager.community_service.domain.value.NewFile;
import vt.voyager.community_service.domain.value.ProcessedFile;
import vt.voyager.community_service.domain.value.Upload;
import vt.voyager.community_service.domain.value.UserId;

@RequiredArgsConstructor
public class AttachmentUseCase implements AttachmentPort {
  private static final int BATCH = 500;

  private final ConversationRepository conversations;
  private final AttachmentRepository attachments;
  private final AttachmentQueryPort attachmentQuery;
  private final ObjectStoragePort storage;
  private final MessageablePort messageable;
  private final EventPublisherPort events;
  private final VideoQuotaRepository videos;
  private final PostFilesUseCase postFiles;
  private final Clock clock;

  @Override
  public UploadBatch prepareUploads(UUID me, UUID conversationId, List<NewFile> files) {
    var kind = NewFile.requireAcceptable(files);
    var owner = new UserId(me);
    var conversation = conversationOf(owner, new ConversationId(conversationId));
    if (conversation.kind() == ConversationKind.DIRECT
        && !messageable.between(owner, conversation.peerOf(owner)).allowed()) {
      throw new NotMessageableException();
    }
    var ids = files.stream().map(it -> new AttachmentId(UUID.randomUUID())).toList();
    var uploads = new ArrayList<Upload>();
    for (int i = 0; i < ids.size(); i++) {
      var file = files.get(i);
      uploads.add(
          new Upload(Attachment.objectKeyOf(ids.get(i)), file.contentType(), file.size()));
    }
    var expiresAt = clock.instant().plus(kind.uploadLink());
    // Hỏi kho trước khi ghi: kho ngừng thì không còn lại dòng nào.
    var urls = storage.presignUploads(uploads, kind.uploadLink());
    var slots = new ArrayList<UploadSlot>();
    for (int i = 0; i < ids.size(); i++) {
      slots.add(new UploadSlot(ids.get(i).value(), urls.get(i), expiresAt));
    }
    return new UploadBatch(conversationId, owner, kind, slots);
  }

  @Override
  public void storeUploads(UploadBatch batch) {
    // Xin song song vượt 20 video (write skew): khoá người rồi mới đọc giờ, đếm và ghi.
    var quota = batch.kind() == AttachmentKind.VIDEO ? videos.lock(batch.owner()) : null;
    // Cắt về độ chính xác của database: retryAt tính lại từ dòng đã ghi phải khớp.
    var now = clock.instant().truncatedTo(ChronoUnit.MICROS);
    var conversation = new ConversationId(batch.conversationId());
    var files =
        batch.slots().stream()
            .map(
                it ->
                    Attachment.request(
                        new AttachmentId(it.attachmentId()),
                        conversation,
                        batch.owner(),
                        batch.kind(),
                        now))
            .toList();
    if (quota != null) {
      files.forEach(it -> quota.ask(it.id(), now));
      videos.save(quota);
    }
    attachments.add(files);
  }

  @Override
  public Gallery list(UUID me, UUID conversationId, GalleryCursor after, Integer size) {
    var window = GalleryWindow.of(after, size);
    var id = new ConversationId(conversationId);
    conversationOf(new UserId(me), id);
    // Lấy dư một dòng để biết còn trang sau.
    var found = attachmentQuery.gallery(id, window, window.size() + 1);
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
    // Thu hồi hoặc job cùng lúc với kết quả (file mồ côi, hai kết cục): khoá dòng file rồi mới xét
    // trạng thái; ai tới sau thấy kết quả của người trước.
    var file = attachments.lock(new AttachmentId(attachmentId));
    var processed = new ProcessedFile(assetId, width, height, durationMs);
    if (file.isPresent() && file.get().ready(processed)) {
      attachments.save(List.of(file.get()));
      announce(file.get().message());
    } else if (!file.map(Attachment::result).map(it -> it.assetId().equals(assetId)).orElse(false)
        && !postFiles.ready(attachmentId, processed)) {
      // Lạ, đã thu hồi hoặc đã thành lỗi: không ai còn dùng được file vừa tạo.
      events.publish(new MediaDeleteRequested(assetId));
    }
  }

  @Override
  public void failed(UUID eventId, UUID attachmentId, AttachmentError error) {
    if (!attachments.firstTime(eventId)) {
      return;
    }
    // Hai kết cục cho một file: khoá dòng file rồi mới xét trạng thái, như ready.
    var file = attachments.lock(new AttachmentId(attachmentId));
    if (file.isEmpty()) {
      // Không phải file của tin nào thì tìm ở file của bài viết.
      postFiles.failed(attachmentId, error);
    } else if (file.get().fail(error)) {
      attachments.save(List.of(file.get()));
      announce(file.get().message());
    }
  }

  @Override
  public boolean cleanUp() {
    var now = clock.instant();
    var before = now.minus(Attachment.GIVE_UP_AFTER);
    // Hai instance hoặc job chạy lại: mỗi lô khoá dòng của mình và bỏ qua dòng đang bị giữ.
    int removed = attachments.removeAbandoned(before, BATCH);
    // Job và kết quả cùng lúc (hai kết cục cho một file): khoá rồi mới xét trạng thái.
    var stuck =
        attachments.lockStuck(before, BATCH).stream().filter(it -> it.giveUp(now)).toList();
    if (!stuck.isEmpty()) {
      attachments.save(stuck);
    }
    stuck.stream().map(Attachment::message).distinct().forEach(this::announce);
    // Lượt còn tính không bao giờ cũ hơn mốc này: gửi tính 24 giờ, xin chưa gửi tính 1 giờ.
    int uses = videos.removeOld(before, BATCH);
    boolean more = postFiles.cleanUp(now, BATCH);
    return more || removed == BATCH || stuck.size() == BATCH || uses == BATCH;
  }

  /** Nhóm có thể vừa bị xoá (người cuối rời): khi đó không còn ai để báo. */
  private void announce(MessageId message) {
    conversations
        .find(message.conversation())
        .ifPresent(
            conversation ->
                events.publish(
                    new MessageChanged(
                        message.conversation().value(),
                        message.seq(),
                        conversation.memberIds())));
  }

  private Conversation conversationOf(UserId user, ConversationId id) {
    var conversation = conversations.find(id).orElseThrow(NotFoundException::new);
    conversation.member(user);
    return conversation;
  }
}
