package vt.voyager.community_service.application.port.inbound;

import java.util.UUID;
import vt.voyager.community_service.application.dto.CommentReactionDraft;
import vt.voyager.community_service.application.dto.ReactionDraft;
import vt.voyager.community_service.application.dto.ReactionPeople;
import vt.voyager.community_service.application.dto.ReactionState;
import vt.voyager.community_service.domain.value.ReactorCursor;

public interface ReactionPort {
  /** Quyền, loại, hạn mức; gọi mạng nên chạy ngoài giao dịch. */
  ReactionDraft check(UUID me, boolean moderator, UUID postId, String kind);

  /** Như {@link #check}, cho việc bỏ cảm xúc. */
  ReactionDraft checkRemoval(UUID me, boolean moderator, UUID postId);

  /** Ghi trong một giao dịch. */
  ReactionState apply(ReactionDraft draft);

  ReactionPeople people(
      UUID me,
      boolean moderator,
      UUID postId,
      String kind,
      ReactorCursor after,
      Integer size);

  /** Như {@link #check}, cho bình luận; không xem được thì là bình luận không còn. */
  CommentReactionDraft checkComment(UUID me, boolean moderator, UUID commentId, String kind);

  CommentReactionDraft checkCommentRemoval(UUID me, boolean moderator, UUID commentId);

  ReactionState applyToComment(CommentReactionDraft draft);

  ReactionPeople commentPeople(
      UUID me,
      boolean moderator,
      UUID commentId,
      String kind,
      ReactorCursor after,
      Integer size);
}
