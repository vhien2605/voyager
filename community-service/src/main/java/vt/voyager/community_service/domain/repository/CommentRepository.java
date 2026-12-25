package vt.voyager.community_service.domain.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.community_service.domain.aggregate.Comment;
import vt.voyager.community_service.domain.value.CommentId;
import vt.voyager.community_service.domain.value.Mention;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.UserId;

/** Mọi thao tác ghi ở đây phải chạy sau khi đã khoá dòng bài (ADR-004). */
public interface CommentRepository extends Repository<Comment> {
  void add(Comment comment);

  /** Không xét quyền. */
  Optional<Comment> find(CommentId id);

  Optional<Comment> findSent(UserId author, UUID clientCommentId);

  /** Ghi lại chữ, version và giờ sửa. */
  void save(Comment comment);

  /** Ghi người được nhắc của bình luận, thay toàn bộ bản cũ. */
  void saveMentions(Comment comment, List<Mention> mentions);

  List<Mention> mentionsOf(CommentId id);

  /** Ghi lại số câu trả lời, số cảm xúc và revision; không đụng chữ. */
  void saveCounts(Comment comment);

  /**
   * Xoá bình luận, gốc thì cả nhánh, kèm người được nhắc và cảm xúc trong đó.
   *
   * @return mã các dòng đã xoá
   */
  List<CommentId> remove(Comment comment);

  /** Xoá mọi bình luận khi xoá bài. */
  void deleteOfPost(PostId postId);
}
