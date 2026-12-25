package vt.voyager.community_service.application.port.outbound;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import vt.voyager.community_service.domain.aggregate.Comment;
import vt.voyager.community_service.domain.value.CommentCursor;
import vt.voyager.community_service.domain.value.CommentVisibility;

/** Đọc nhiều bình luận theo luật hiện; chỉ để đọc, không lưu lại. */
public interface CommentQueryPort {
  /** Trong các mã này, những bình luận hiện được (chưa xét người bị khoá). */
  List<Comment> findVisible(CommentVisibility visibility, Collection<UUID> ids);

  /** Bình luận gốc của bài, mới nhất trước. */
  List<Comment> roots(UUID postId, CommentVisibility visibility, CommentCursor after, int limit);

  /** Câu trả lời của một nhánh, cũ trước. */
  List<Comment> replies(UUID rootId, CommentVisibility visibility, CommentCursor after, int limit);
}
