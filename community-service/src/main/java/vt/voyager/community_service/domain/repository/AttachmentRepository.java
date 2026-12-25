package vt.voyager.community_service.domain.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.community_service.domain.value.AttachmentError;
import vt.voyager.community_service.domain.value.AttachmentKind;
import vt.voyager.community_service.domain.value.GalleryItem;
import vt.voyager.community_service.domain.value.GalleryWindow;
import vt.voyager.community_service.domain.value.MessageRef;
import vt.voyager.community_service.domain.value.StoredUpload;
import vt.voyager.community_service.domain.value.Upload;
import vt.voyager.community_service.domain.value.UserId;

public interface AttachmentRepository {
  void add(
      UUID conversation,
      UserId owner,
      AttachmentKind kind,
      List<Upload> uploads,
      Instant now);

  /** Trong các id này, những file của người này, của cuộc trò chuyện này, còn gửi được. */
  List<StoredUpload> sendable(UUID conversation, UserId owner, List<UUID> ids, Instant askedAfter);

  /**
   * Gắn file vào tin theo đúng thứ tự của {@code ids} và chuyển sang chờ xử lý, chỉ những file còn
   * gửi được; trả những file đã gắn.
   */
  List<StoredUpload> attach(
      UUID conversation,
      UserId owner,
      List<UUID> ids,
      long seq,
      Instant askedAfter,
      Instant now);

  /** Xoá file của một tin; trả asset của những file đã có kết quả. */
  List<UUID> removeOf(UUID conversation, long seq);

  /** Xoá file của cả cuộc trò chuyện, kể cả file chưa gửi; trả asset của những file đã có. */
  List<UUID> removeAll(UUID conversation);

  /** Trả {@code false} khi event này đã xử lý rồi. */
  boolean firstTime(UUID eventId);

  /** Chỉ file đang chờ xử lý mới đổi; trả tin chứa nó. */
  Optional<MessageRef> complete(
      UUID id, UUID assetId, Integer width, Integer height, Integer durationMs);

  Optional<MessageRef> fail(UUID id, AttachmentError error);

  Optional<UUID> assetOf(UUID id);

  /** Xoá tối đa {@code limit} dòng chưa gửi, xin trước {@code askedBefore}; trả số dòng đã xoá. */
  int removeAbandoned(Instant askedBefore, int limit);

  /** Chuyển tối đa {@code limit} file chờ xử lý từ trước {@code startedBefore} thành lỗi. */
  List<MessageRef> failStuck(Instant startedBefore, int limit);

  /** File đã xử lý xong, tin mới trước, trong một tin thì file cuối trước. */
  List<GalleryItem> gallery(UUID conversation, GalleryWindow window, int limit);
}
