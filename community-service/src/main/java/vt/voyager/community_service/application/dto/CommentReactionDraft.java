package vt.voyager.community_service.application.dto;

import java.util.UUID;
import vt.voyager.community_service.domain.value.Circle;
import vt.voyager.community_service.domain.value.ReactionKind;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/**
 * Như {@link ReactionDraft}, cho bình luận; kèm những gì phải hỏi qua mạng để biết người viết có
 * được báo không. {@code writerCircle} trống khi tự bày tỏ với bình luận của mình.
 */
public record CommentReactionDraft(
    Viewer viewer,
    UUID postId,
    UUID commentId,
    ReactionKind kind,
    Circle authorCircle,
    UserId rootWriter,
    Circle writerCircle) {}
