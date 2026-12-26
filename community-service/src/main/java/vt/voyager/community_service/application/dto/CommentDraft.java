package vt.voyager.community_service.application.dto;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import vt.voyager.community_service.domain.aggregate.Comment;
import vt.voyager.community_service.domain.value.Circle;
import vt.voyager.community_service.domain.value.Mention;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/**
 * Bình luận đã hỏi xong mọi thứ bên ngoài, chờ ghi. {@code answered} trống khi là bình luận gốc;
 * {@code visible} sai khi người viết không thấy được bình luận đang trả lời.
 */
public record CommentDraft(
    Viewer viewer,
    UUID postId,
    UUID clientCommentId,
    String text,
    Comment answered,
    UserId rootWriter,
    boolean visible,
    Circle authorCircle,
    List<Mention> mentions,
    Set<UserId> mentioned,
    Map<UserId, Circle> circles,
    Set<UserId> present,
    UUID attachmentId) {}
