package vt.voyager.community_service.domain.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.community_service.domain.aggregate.Comment;
import vt.voyager.community_service.domain.value.CommentCursor;
import vt.voyager.community_service.domain.value.CommentVisibility;
import vt.voyager.community_service.domain.value.UserId;

/** Mọi thao tác ghi ở đây phải chạy sau khi đã khoá dòng bài (ADR-004). */
public interface CommentRepository {
  /** Lưu và cộng số bình luận của bài, số câu trả lời của gốc. */
  void add(Comment comment);

  /** Không xét quyền. */
  Optional<Comment> find(UUID id);

  Optional<Comment> findSent(UserId author, UUID clientCommentId);

  /** Trong các mã này, những bình luận hiện được (chưa xét người bị khoá). */
  List<Comment> findVisible(CommentVisibility visibility, Collection<UUID> ids);

  /** Bình luận gốc của bài, mới nhất trước. */
  List<Comment> roots(UUID postId, CommentVisibility visibility, CommentCursor after, int limit);

  /** Câu trả lời của một nhánh, cũ trước. */
  List<Comment> replies(UUID rootId, CommentVisibility visibility, CommentCursor after, int limit);

  /** Đổi chữ, tăng version; chỉ chữ khác mới đánh dấu đã sửa. */
  void edit(UUID id, String text, Instant at);

  /**
   * Xoá bình luận, gốc thì cả nhánh, và trừ đúng số dòng vừa xoá.
   *
   * @return mã các dòng đã xoá
   */
  List<UUID> remove(Comment comment);

  /** Xoá mọi bình luận khi xoá bài. */
  void deleteOfPost(UUID postId);

  /** Tắt hoặc bật bình luận; version của bài không đổi. */
  void setCommenting(UUID postId, boolean open);
}
