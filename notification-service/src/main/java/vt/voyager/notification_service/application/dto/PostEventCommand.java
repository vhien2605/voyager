package vt.voyager.notification_service.application.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import vt.voyager.notification_service.domain.value.ContentKind;
import vt.voyager.notification_service.domain.value.NoticeReason;

public sealed interface PostEventCommand {
  UUID eventId();

  record ReactionChanged(
      UUID eventId,
      Instant occurredAt,
      UUID postId,
      UUID commentId,
      UUID ownerId,
      UUID actorId,
      boolean present,
      long revision)
      implements PostEventCommand {}

  record CommentCreated(
      UUID eventId,
      Instant occurredAt,
      UUID postId,
      UUID commentId,
      UUID rootId,
      UUID actorId,
      Map<UUID, NoticeReason> notices)
      implements PostEventCommand {}

  record CommentsDeleted(UUID eventId, UUID postId, List<UUID> commentIds)
      implements PostEventCommand {}

  record Mentioned(
      UUID eventId,
      Instant occurredAt,
      UUID postId,
      UUID commentId,
      UUID actorId,
      List<UUID> recipientIds)
      implements PostEventCommand {}

  record ContentRemoved(
      UUID eventId, Instant occurredAt, UUID recipientId, ContentKind contentKind, Instant contentAt)
      implements PostEventCommand {}
}
