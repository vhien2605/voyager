package vt.voyager.community_service.application.port.outbound;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import vt.voyager.community_service.application.dto.CommentWriter;
import vt.voyager.community_service.domain.aggregate.Comment;
import vt.voyager.community_service.domain.value.CommentCursor;
import vt.voyager.community_service.domain.value.CommentVisibility;
import vt.voyager.community_service.domain.value.Mention;
import vt.voyager.community_service.application.dto.AttachmentView;

/** Đọc nhiều bình luận theo luật hiện; chỉ để đọc, không lưu lại. */
public interface CommentQueryPort {
  /** Trong các mã này, những bình luận hiện được (chưa xét người bị khoá). */
  List<Comment> findVisible(CommentVisibility visibility, Collection<UUID> ids);

  /**
   * Người viết các bình luận đang hiện, mới nhất trước (chưa xét người bị khoá).
   *
   * @param only chỉ xét những người này; trống là mọi người
   * @param limit số bình luận mới nhất được xét
   */
  List<CommentWriter> writers(
      UUID postId, CommentVisibility visibility, Collection<UUID> only, int limit);

  /** Người được nhắc trong các bình luận; bình luận không nhắc ai thì vắng. */
  Map<UUID, List<Mention>> mentions(Collection<UUID> commentIds);

  /** Ảnh của các bình luận; bình luận không có ảnh thì vắng. */
  Map<UUID, AttachmentView> pictures(Collection<UUID> commentIds);

  /** Bình luận gốc của bài, mới nhất trước. */
  List<Comment> roots(UUID postId, CommentVisibility visibility, CommentCursor after, int limit);

  /** Câu trả lời của một nhánh, cũ trước. */
  List<Comment> replies(UUID rootId, CommentVisibility visibility, CommentCursor after, int limit);
}
