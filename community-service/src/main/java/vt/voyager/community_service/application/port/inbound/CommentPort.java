package vt.voyager.community_service.application.port.inbound;

import java.util.List;
import java.util.UUID;
import vt.voyager.community_service.application.dto.CommentChange;
import vt.voyager.community_service.application.dto.CommentCheck;
import vt.voyager.community_service.application.dto.CommentDraft;
import vt.voyager.community_service.application.dto.CommentPage;
import vt.voyager.community_service.application.dto.CommentThread;
import vt.voyager.community_service.application.dto.CommentView;
import vt.voyager.community_service.application.dto.MentionInput;
import vt.voyager.community_service.application.dto.SentComment;
import vt.voyager.community_service.domain.aggregate.Comment;
import vt.voyager.community_service.domain.value.CommentCursor;
import vt.voyager.community_service.domain.value.Viewer;

/**
 * Mỗi thao tác ghi gồm hai bước: {@code check...} hỏi quyền (có gọi mạng, ngoài giao dịch), rồi bước
 * ghi chạy trong giao dịch.
 */
public interface CommentPort {
  CommentCheck check(
      UUID me,
      UUID postId,
      UUID clientCommentId,
      UUID replyToId,
      String text,
      UUID attachmentId,
      List<MentionInput> mentions);

  SentComment store(CommentDraft draft);

  /** Ghép một bình luận của chính người gọi để trả lời; không lỗi khi chưa hỏi được tên. */
  CommentView own(Viewer viewer, Comment comment);

  CommentPage roots(
      UUID me, boolean moderator, UUID postId, CommentCursor after, Integer size);

  CommentPage replies(
      UUID me, boolean moderator, UUID rootId, CommentCursor after, Integer size);

  CommentThread get(UUID me, boolean moderator, UUID commentId);

  CommentChange checkEdit(
      UUID me, UUID commentId, String text, UUID attachmentId, List<MentionInput> mentions);

  Comment edit(CommentChange change, long version);

  CommentChange checkRemove(UUID me, UUID commentId);

  void remove(CommentChange change);

  /** Trả người xem đã qua cửa và là người đăng. */
  Viewer checkCommenting(UUID me, boolean moderator, UUID postId);

  void setCommenting(Viewer author, UUID postId, boolean open);
}
