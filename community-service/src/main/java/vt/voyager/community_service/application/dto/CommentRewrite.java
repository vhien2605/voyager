package vt.voyager.community_service.application.dto;

import java.util.Map;
import java.util.Set;
import vt.voyager.community_service.domain.value.Circle;
import vt.voyager.community_service.domain.value.MarkedText;
import vt.voyager.community_service.domain.value.UserId;
import java.util.UUID;

/** Chữ mới của một bình luận và những gì đã hỏi sẵn để biết báo cho ai trong số người mới. */
public record CommentRewrite(
    MarkedText marked,
    Circle authorCircle,
    UserId rootWriter,
    Map<UserId, Circle> circles,
    Set<UserId> present,
    UUID attachmentId) {}
