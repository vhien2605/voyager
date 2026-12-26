package vt.voyager.community_service.domain.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.community_service.domain.aggregate.PostAttachment;
import vt.voyager.community_service.domain.value.AttachmentId;
import vt.voyager.community_service.domain.value.FilePlace;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.CommentId;

/** File của bài viết và bình luận. File đã gắn chỉ được đổi khi đang khoá dòng bài. */
public interface PostAttachmentRepository extends Repository<PostAttachment> {
  /** Trả {@code false} khi event kết quả này đã xử lý rồi. */
  boolean firstTime(UUID eventId);

  /** Các file vừa xin trong cùng một yêu cầu. */
  void add(List<PostAttachment> files);

  /** Không khoá; để biết kết quả xử lý thuộc bài nào trước khi khoá bài đó. */
  Optional<PostAttachment> find(AttachmentId id);

  /** Trong các id này, những file của người này; không khoá. */
  List<PostAttachment> find(UserId owner, List<AttachmentId> ids);

  /** Như {@link #find(UserId, List)} nhưng khoá các dòng tới hết giao dịch, theo thứ tự id. */
  List<PostAttachment> lock(UserId owner, List<AttachmentId> ids);

  Optional<PostAttachment> lock(AttachmentId id);

  /** Khoá file ở một chỗ, theo thứ tự hiện. */
  List<PostAttachment> lock(FilePlace place);

  /**
   * Khoá dòng của tối đa {@code limit} bài có file chờ xử lý từ trước {@code startedBefore}, bỏ qua
   * bài đang bị giữ; trả mã các bài đã khoá.
   */
  List<PostId> lockStuckPosts(Instant startedBefore, int limit);

  /** Khoá các file quá hạn đó của những bài đã khoá. */
  List<PostAttachment> lockStuck(List<PostId> posts, Instant startedBefore);

  /** Ghi lại các file đang khoá. */
  void save(List<PostAttachment> files);

  /** Xoá các file; trả asset của những file đã có kết quả. */
  List<UUID> remove(List<AttachmentId> ids);

  /** Xoá file của bài và của mọi bình luận trong bài; trả asset của những file đã có kết quả. */
  List<UUID> removeAllOfPost(PostId post);

  /** Xoá ảnh của các bình luận này trong bài; trả asset của những file đã có kết quả. */
  List<UUID> removeAllOfComments(PostId post, List<CommentId> comments);

  /** Xoá tối đa {@code limit} dòng chưa gắn, xin trước {@code askedBefore}; trả số dòng đã xoá. */
  int removeAbandoned(Instant askedBefore, int limit);
}
