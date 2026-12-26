package vt.voyager.community_service.application.usecase;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.FileChange;
import vt.voyager.community_service.application.dto.PostUploadBatch;
import vt.voyager.community_service.application.dto.UploadSlot;
import vt.voyager.community_service.application.port.inbound.PostFilePort;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.aggregate.PostAttachment;
import vt.voyager.community_service.domain.aggregate.VideoQuota;
import vt.voyager.community_service.domain.event.ImageRequested;
import vt.voyager.community_service.domain.event.MediaDeleteRequested;
import vt.voyager.community_service.domain.event.PostIndexChanged;
import vt.voyager.community_service.domain.event.PostFilesChanged;
import vt.voyager.community_service.domain.event.VideoRequested;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.exception.UploadMissingException;
import vt.voyager.community_service.domain.port.EventPublisherPort;
import vt.voyager.community_service.domain.port.ObjectStoragePort;
import vt.voyager.community_service.domain.repository.PostAttachmentRepository;
import vt.voyager.community_service.domain.repository.PostRepository;
import vt.voyager.community_service.domain.repository.VideoQuotaRepository;
import vt.voyager.community_service.domain.value.AttachmentError;
import vt.voyager.community_service.domain.value.AttachmentId;
import vt.voyager.community_service.domain.value.AttachmentKind;
import vt.voyager.community_service.domain.value.FilePlace;
import vt.voyager.community_service.domain.value.NewFile;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.ProcessedFile;
import vt.voyager.community_service.domain.value.Upload;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.AttachmentStatus;
import vt.voyager.community_service.domain.value.CommentId;

/**
 * Vòng đời file của bài viết: xin tải, gắn khi đăng hoặc sửa, nhận kết quả, xoá và dọn. Trừ
 * {@code prepareUploads} và {@code prepare} (gọi kho, ngoài giao dịch), mọi phương thức chạy trong
 * giao dịch của người gọi. Thứ tự khoá: người (bài, rồi video), dòng bài, rồi các dòng file.
 */
@RequiredArgsConstructor
public class PostFilesUseCase implements PostFilePort {
  private static final int BATCH = 500;

  private final PostAttachmentRepository files;
  private final PostRepository posts;
  private final ObjectStoragePort storage;
  private final EventPublisherPort events;
  private final VideoQuotaRepository videos;
  private final Clock clock;

  @Override
  public PostUploadBatch prepareUploads(UUID me, List<NewFile> request) {
    var kinds = NewFile.requireForPost(request);
    var ids = request.stream().map(it -> new AttachmentId(UUID.randomUUID())).toList();
    var uploads = new ArrayList<Upload>();
    for (int i = 0; i < ids.size(); i++) {
      var file = request.get(i);
      uploads.add(
          new Upload(PostAttachment.objectKeyOf(ids.get(i)), file.contentType(), file.size()));
    }
    // Ảnh và video có hạn link khác nhau nên ký theo từng loại. Hỏi kho trước khi ghi.
    var slots = new UploadSlot[ids.size()];
    var now = clock.instant();
    for (var kind : AttachmentKind.values()) {
      var at = new ArrayList<Integer>();
      for (int i = 0; i < kinds.size(); i++) {
        if (kinds.get(i) == kind) {
          at.add(i);
        }
      }
      if (at.isEmpty()) {
        continue;
      }
      List<URI> urls =
          storage.presignUploads(at.stream().map(uploads::get).toList(), kind.uploadLink());
      for (int i = 0; i < at.size(); i++) {
        slots[at.get(i)] =
            new UploadSlot(ids.get(at.get(i)).value(), urls.get(i), now.plus(kind.uploadLink()));
      }
    }
    return new PostUploadBatch(new UserId(me), kinds, Arrays.asList(slots));
  }

  @Override
  public void storeUploads(PostUploadBatch batch) {
    // Xin song song vượt 20 video (write skew): khoá theo người, giữ tới hết giao dịch, rồi mới
    // đọc giờ, đếm và ghi.
    var quota =
        batch.kinds().contains(AttachmentKind.VIDEO) ? videos.lock(batch.owner()) : null;
    var now = clock.instant().truncatedTo(ChronoUnit.MICROS);
    var added = new ArrayList<PostAttachment>();
    for (int i = 0; i < batch.slots().size(); i++) {
      var id = new AttachmentId(batch.slots().get(i).attachmentId());
      added.add(PostAttachment.request(id, batch.owner(), batch.kinds().get(i), now));
    }
    if (quota != null) {
      added.stream()
          .filter(it -> it.kind() == AttachmentKind.VIDEO)
          .forEach(it -> quota.ask(it.id(), now));
      videos.save(quota);
    }
    files.add(added);
  }

  /** Kiểm danh sách và hỏi kho, ngoài giao dịch. Id không dùng được thì lúc ghi sẽ bị từ chối. */
  public FileChange prepare(UserId me, List<UUID> requested) {
    var ids = requested == null ? List.<UUID>of() : requested;
    PostAttachment.requireSendable(ids);
    if (ids.isEmpty()) {
      return new FileChange(ids, false);
    }
    var now = clock.instant();
    var mine =
        files.find(me, ids.stream().map(AttachmentId::new).toList()).stream()
            .filter(it -> it.sendable(me, now))
            .collect(Collectors.toMap(it -> it.id().value(), Function.identity()));
    var missing =
        ids.stream()
            .filter(mine::containsKey)
            .filter(id -> !storage.hasUpload(mine.get(id).objectKey()))
            .toList();
    if (!missing.isEmpty()) {
      throw new UploadMissingException(missing);
    }
    return new FileChange(
        ids, mine.values().stream().anyMatch(it -> it.kind() == AttachmentKind.VIDEO));
  }

  /** Kiểm ảnh của một bình luận và hỏi kho, ngoài giao dịch; trống là không có ảnh. */
  public void preparePicture(UserId me, UUID picture) {
    if (picture == null) {
      return;
    }
    var found =
        files.find(me, List.of(new AttachmentId(picture))).stream()
            .filter(it -> it.sendable(me, clock.instant()))
            .findFirst();
    if (found.isEmpty()) {
      // Lúc ghi sẽ xét lại: có thể chính là ảnh bình luận đang giữ.
      return;
    }
    if (found.get().kind() != AttachmentKind.IMAGE) {
      throw new InvalidFieldException("attachmentId");
    }
    if (!storage.hasUpload(found.get().objectKey())) {
      throw new UploadMissingException(List.of(picture));
    }
  }

  /**
   * Đưa ảnh của một bình luận về đúng {@code wanted} (trống là không còn ảnh); trả {@code true} khi
   * đổi. Người gọi đã khoá dòng bài.
   */
  public boolean savePicture(PostId post, CommentId comment, UserId writer, UUID wanted) {
    var place = new FilePlace(post, comment);
    var current = files.lock(place).stream().map(PostAttachment::id).toList();
    var id = wanted == null ? null : new AttachmentId(wanted);
    if (id == null ? current.isEmpty() : current.contains(id)) {
      return false;
    }
    PostAttachment added = null;
    if (id != null) {
      var now = clock.instant();
      // Hai nơi cùng lấy một file: khoá dòng rồi mới xét.
      added =
          files.lock(writer, List.of(id)).stream()
              .filter(it -> it.kind() == AttachmentKind.IMAGE && it.sendable(writer, now))
              .findFirst()
              .orElseThrow(() -> new InvalidFieldException("attachmentId"));
      added.attach(place, writer, 1, now);
    }
    if (!current.isEmpty()) {
      askToDelete(files.remove(current));
    }
    if (added != null) {
      files.save(List.of(added));
      events.publish(new ImageRequested(added.id().value(), writer.value(), added.objectKey()));
    }
    return true;
  }

  /** Xoá ảnh của các bình luận; người gọi đã khoá dòng bài. */
  public void removeOfComments(PostId post, List<CommentId> comments) {
    askToDelete(files.removeAllOfComments(post, comments));
  }

  /** Gắn video mới thì khoá người trước khi khoá dòng bài, cùng khoá với lúc xin tải. */
  public VideoQuota lockVideo(UserId owner, FileChange change) {
    return change.video() ? videos.lock(owner) : null;
  }

  /** File của bài sau khi lưu: bộ hay thứ tự có đổi không, và trạng thái từng file. */
  public record Saved(boolean changed, List<AttachmentStatus> statuses) {}

  /**
   * Đưa file của bài về đúng danh sách của {@code change}. Người gọi đã khoá dòng bài (bài mới thì
   * chưa ai thấy); sửa chữ xong thì người gọi xét lại bài hỏng từ {@link Saved#statuses}.
   */
  public Saved save(Post post, FileChange change, VideoQuota quota) {
    return arrange(post, change, quota, false);
  }

  /**
   * File cho bản sửa đang chờ: file mới gắn vào bài với dấu "thuộc Draft" và được xử lý ngay, file
   * đang hiện giữ nguyên chỗ; chỉ file của Draft cũ không còn dùng bị xoá.
   */
  public void stage(Post post, FileChange change, VideoQuota quota) {
    arrange(post, change, quota, true);
  }

  /** Bỏ file chỉ thuộc Draft; người gọi đã khoá dòng bài. */
  public void dropStaged(PostId post) {
    var staged =
        files.lock(new FilePlace(post, null)).stream()
            .filter(PostAttachment::draft)
            .map(PostAttachment::id)
            .toList();
    if (!staged.isEmpty()) {
      askToDelete(files.remove(staged));
    }
  }

  /** Các file đang hiện của bài có đúng là {@code ids}, đúng thứ tự không. */
  public boolean unchanged(PostId post, List<UUID> ids) {
    return live(files.lock(new FilePlace(post, null)))
        .map(it -> it.id().value())
        .toList()
        .equals(ids);
  }

  private static Stream<PostAttachment> live(List<PostAttachment> ofPost) {
    return ofPost.stream().filter(it -> !it.draft());
  }

  private Saved arrange(Post post, FileChange change, VideoQuota quota, boolean staged) {
    var author = post.authorId();
    var place = new FilePlace(post.id(), null);
    var ids = change.ids().stream().map(AttachmentId::new).toList();
    if (!ids.isEmpty() && post.sharedPostId() != null) {
      throw new InvalidFieldException("attachmentIds");
    }
    var current = files.lock(place);
    var before = live(current).map(PostAttachment::id).toList();
    var byId = new LinkedHashMap<AttachmentId, PostAttachment>();
    current.forEach(it -> byId.put(it.id(), it));
    var addedIds = ids.stream().filter(it -> !byId.containsKey(it)).toList();
    // Hai bài cùng lấy một file: khoá các dòng rồi mới xét; thiếu file nào thì cả giao dịch
    // rollback.
    var added = addedIds.isEmpty() ? List.<PostAttachment>of() : files.lock(author, addedIds);
    if (added.size() != addedIds.size()) {
      throw new InvalidFieldException("attachmentIds");
    }
    added.forEach(it -> byId.put(it.id(), it));
    var now = clock.instant();
    var after = ids.stream().map(byId::get).toList();
    for (int i = 0; i < after.size(); i++) {
      var file = after.get(i);
      if (addedIds.contains(file.id())) {
        file.attach(place, author, i + 1, now);
        if (staged) {
          file.stage();
        }
      } else if (!staged) {
        file.moveTo(i + 1);
        file.unstage();
      }
    }
    if (!AttachmentKind.fitOnePost(after.stream().map(PostAttachment::kind).toList())) {
      throw new InvalidFieldException("attachmentIds");
    }
    var removed =
        current.stream()
            .filter(it -> (!staged || it.draft()) && !ids.contains(it.id()))
            .map(PostAttachment::id)
            .toList();
    if (!removed.isEmpty()) {
      // Kết quả xử lý ghi cùng lúc (file mồ côi): đang khoá dòng bài nên kết quả phải chờ, rồi
      // thấy dòng đã mất và tự xin xoá.
      askToDelete(files.remove(removed));
    }
    var written = after.stream().filter(it -> !staged || addedIds.contains(it.id())).toList();
    if (!written.isEmpty()) {
      files.save(written);
    }
    for (var file : after) {
      if (!addedIds.contains(file.id())) {
        continue;
      }
      var id = file.id().value();
      if (file.kind() == AttachmentKind.VIDEO) {
        quota.markSent(file.id(), now);
        events.publish(new VideoRequested(id, author.value(), file.objectKey()));
      } else {
        events.publish(new ImageRequested(id, author.value(), file.objectKey()));
      }
    }
    if (quota != null) {
      videos.save(quota);
    }
    return new Saved(!before.equals(ids), after.stream().map(PostAttachment::status).toList());
  }

  /** Xoá mọi file của bài; người gọi đã khoá dòng bài. */
  public void removeOfPost(PostId post) {
    askToDelete(files.removeAllOfPost(post));
  }

  @Override
  public void ready(
      UUID eventId,
      UUID attachmentId,
      UUID assetId,
      Integer width,
      Integer height,
      Integer durationMs) {
    if (files.firstTime(eventId)
        && !settleReady(attachmentId, new ProcessedFile(assetId, width, height, durationMs))) {
      // Lạ, đã bị bớt hoặc đã thành lỗi: không ai còn dùng được file vừa tạo.
      events.publish(new MediaDeleteRequested(assetId));
    }
  }

  @Override
  public void failed(UUID eventId, UUID attachmentId, AttachmentError error) {
    if (files.firstTime(eventId)) {
      settleFailed(attachmentId, error);
    }
  }

  @Override
  public boolean cleanUp() {
    var now = clock.instant();
    // Lượt còn tính không bao giờ cũ hơn mốc này: gửi tính 24 giờ, xin chưa gửi tính 1 giờ.
    int uses = videos.removeOld(now.minus(PostAttachment.GIVE_UP_AFTER), BATCH);
    boolean more = cleanUpFiles(now);
    return more || uses == BATCH;
  }

  /**
   * Kết quả xử lý một file. Trả {@code false} khi asset này không còn ai dùng: không phải file của
   * bài, đã bị bớt, bài đã xoá, hoặc file đã thành lỗi.
   */
  private boolean settleReady(UUID id, ProcessedFile result) {
    var key = new AttachmentId(id);
    var place = files.find(key).map(PostAttachment::place);
    if (place.isEmpty()) {
      return false;
    }
    // Sửa bài cùng lúc (write skew: bài trống mà mọi file hỏng vẫn hiện): khoá dòng bài trước,
    // rồi mới khoá dòng file và tính lại Broken post.
    var post = posts.lock(place.get().post());
    var file = files.lock(key);
    if (post.isPresent() && file.isPresent() && file.get().ready(result)) {
      settle(post.get(), file.get());
      return true;
    }
    return file.map(PostAttachment::result)
        .map(it -> it.assetId().equals(result.assetId()))
        .orElse(false);
  }

  private void settleFailed(UUID id, AttachmentError error) {
    var key = new AttachmentId(id);
    var place = files.find(key).map(PostAttachment::place);
    if (place.isEmpty()) {
      return;
    }
    var post = posts.lock(place.get().post());
    var file = files.lock(key);
    if (post.isPresent() && file.isPresent() && file.get().fail(error)) {
      settle(post.get(), file.get());
    }
  }

  private boolean cleanUpFiles(Instant now) {
    var before = now.minus(PostAttachment.GIVE_UP_AFTER);
    int removed = files.removeAbandoned(before, BATCH);
    // Job và người sửa cùng lúc: khoá dòng bài trước (bỏ qua bài đang bị giữ), rồi mới tới file.
    var locked = files.lockStuckPosts(before, BATCH);
    if (!locked.isEmpty()) {
      var stuck =
          files.lockStuck(locked, before).stream().filter(it -> it.giveUp(now)).toList();
      if (!stuck.isEmpty()) {
        files.save(stuck);
      }
      locked.forEach(id -> posts.find(id).ifPresent(this::refresh));
      stuck.stream()
          .map(it -> announcement(it))
          .distinct()
          .forEach(events::publish);
    }
    return removed == BATCH || locked.size() == BATCH;
  }

  private void settle(Post post, PostAttachment file) {
    files.save(List.of(file));
    refresh(post);
    events.publish(announcement(file));
  }

  private void refresh(Post post) {
    var ofPost = files.lock(new FilePlace(post.id(), null));
    boolean broken = post.broken();
    post.refreshBroken(live(ofPost).map(PostAttachment::status).toList());
    if (broken != post.broken()) {
      post.reindex();
      events.publish(new PostIndexChanged(post.id().value(), post.indexVersion()));
    }
    posts.save(post);
  }

  private static PostFilesChanged announcement(PostAttachment file) {
    var place = file.place();
    return new PostFilesChanged(
        place.post().value(),
        place.comment() == null ? null : place.comment().value(),
        List.of(file.owner().value()));
  }

  private void askToDelete(List<UUID> assets) {
    assets.forEach(asset -> events.publish(new MediaDeleteRequested(asset)));
  }
}
