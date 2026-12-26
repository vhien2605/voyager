package vt.voyager.community_service.domain.event;

import java.util.List;
import java.util.UUID;
import vt.voyager.community_service.domain.value.NoticeReason;

/** Có bình luận mới: chỉ mã và ai được báo vì việc gì, không kèm chữ. */
public record CommentCreated(
    UUID postId, UUID commentId, UUID rootId, UUID actorId, List<Notice> notices)
    implements DomainEvent {

  public record Notice(UUID recipientId, NoticeReason reason) {}
}
