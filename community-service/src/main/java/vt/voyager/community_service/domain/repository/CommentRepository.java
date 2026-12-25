package vt.voyager.community_service.domain.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.community_service.domain.aggregate.Comment;
import vt.voyager.community_service.domain.value.CommentId;
import vt.voyager.community_service.domain.value.UserId;

/** Mọi thao tác ghi ở đây phải chạy sau khi đã khoá dòng bài (ADR-004). */
public interface CommentRepository extends Repository<Comment> {
  /** Lưu và cộng số bình luận của bài. */
  void add(Comment comment);

  /** Không xét quyền. */
  Optional<Comment> find(CommentId id);

  Optional<Comment> findSent(UserId author, UUID clientCommentId);

  /** Ghi lại chữ, version và giờ sửa. */
  void save(Comment comment);

  /** Ghi lại số câu trả lời, số cảm xúc và revision; không đụng chữ. */
  void saveCounts(Comment comment);

  /**
   * Xoá bình luận, gốc thì cả nhánh, và trừ đúng số dòng vừa xoá khỏi số bình luận của bài.
   *
   * @return mã các dòng đã xoá
   */
  List<CommentId> remove(Comment comment);

  /** Xoá mọi bình luận khi xoá bài. */
  void deleteOfPost(UUID postId);

  /** Tắt hoặc bật bình luận; version của bài không đổi. */
  void setCommenting(UUID postId, boolean open);
}
