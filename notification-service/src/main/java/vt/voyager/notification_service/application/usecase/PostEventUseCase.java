package vt.voyager.notification_service.application.usecase;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.notification_service.application.dto.PostEventCommand;
import vt.voyager.notification_service.application.dto.PostEventCommand.CommentCreated;
import vt.voyager.notification_service.application.dto.PostEventCommand.CommentsDeleted;
import vt.voyager.notification_service.application.dto.PostEventCommand.ContentRemoved;
import vt.voyager.notification_service.application.dto.PostEventCommand.Mentioned;
import vt.voyager.notification_service.application.dto.PostEventCommand.ReactionChanged;
import vt.voyager.notification_service.application.port.inbound.PostEventPort;
import vt.voyager.notification_service.domain.repository.ActorMarkRepository;
import vt.voyager.notification_service.domain.repository.InboxRepository;
import vt.voyager.notification_service.domain.repository.NotificationRepository;
import vt.voyager.notification_service.domain.repository.SocialHistoryRepository;
import vt.voyager.notification_service.domain.value.BellChange;
import vt.voyager.notification_service.domain.value.Deed;
import vt.voyager.notification_service.domain.value.UserId;

/**
 * Event có thể lặp, tới sai thứ tự và được xử lý song song. Thứ tự khoá luôn là bài trước, chuông
 * sau.
 */
@RequiredArgsConstructor
public class PostEventUseCase implements PostEventPort {
  private final InboxRepository inbox;
  private final NotificationRepository notifications;
  private final SocialHistoryRepository history;
  private final ActorMarkRepository marks;
  private final Clock clock;

  @Override
  public List<BellChange> handle(PostEventCommand event) {
    return switch (event) {
      case ReactionChanged it -> reaction(it);
      case CommentCreated it -> comment(it);
      case CommentsDeleted it -> deleted(it);
      case Mentioned it -> mentioned(it);
      case ContentRemoved it -> removed(it);
    };
  }

  private List<BellChange> reaction(ReactionChanged event) {
    if (!first(event.postId(), event) || event.ownerId().equals(event.actorId())) {
      return List.of();
    }
    var owner = new UserId(event.ownerId());
    var actor = new UserId(event.actorId());
    var deed = Deed.reaction(event.postId(), event.commentId());
    if (!marks.advance(deed.group(), actor, event.revision(), clock.instant())) {
      return List.of();
    }
    notifications.lockBells(owner);
    if (!event.present()) {
      return notifications.removeActor(owner, deed.group(), actor);
    }
    if (deleted(event.commentId())) {
      return List.of();
    }
    return tell(owner, deed, actor, event.eventId(), event.occurredAt());
  }

  private List<BellChange> comment(CommentCreated event) {
    if (!first(event.postId(), event) || deleted(event.commentId())) {
      return List.of();
    }
    var actor = new UserId(event.actorId());
    var recipients =
        event.notices().keySet().stream()
            .filter(it -> !it.equals(event.actorId()))
            .map(UserId::new)
            .toList();
    notifications.lockBells(recipients.toArray(UserId[]::new));
    return recipients.stream()
        .flatMap(
            recipient ->
                tell(
                    recipient,
                    Deed.comment(
                        event.notices().get(recipient.value()),
                        event.postId(),
                        event.commentId(),
                        event.rootId()),
                    actor,
                    event.eventId(),
                    event.occurredAt())
                    .stream())
        .toList();
  }

  private List<BellChange> deleted(CommentsDeleted event) {
    if (!first(event.postId(), event) || event.commentIds().isEmpty()) {
      return List.of();
    }
    marks.markDeleted(event.commentIds(), clock.instant());
    notifications.lockBells(
        notifications.recipientsOf(event.commentIds()).toArray(UserId[]::new));
    return notifications.removeCauses(event.commentIds());
  }

  private List<BellChange> mentioned(Mentioned event) {
    if (!first(event.postId(), event) || deleted(event.commentId())) {
      return List.of();
    }
    var actor = new UserId(event.actorId());
    var recipients =
        event.recipientIds().stream()
            .filter(it -> !it.equals(event.actorId()))
            .distinct()
            .map(UserId::new)
            .toList();
    notifications.lockBells(recipients.toArray(UserId[]::new));
    var deed = Deed.mention(event.postId(), event.commentId());
    return recipients.stream()
        .flatMap(it -> tell(it, deed, actor, event.eventId(), event.occurredAt()).stream())
        .toList();
  }

  private List<BellChange> removed(ContentRemoved event) {
    var recipient = new UserId(event.recipientId());
    notifications.lockBells(recipient);
    if (!inbox.markReceived(event.eventId())) {
      return List.of();
    }
    return notifications.addContentRemoved(
        recipient,
        event.contentKind(),
        event.contentAt(),
        sourceKey(event.eventId()),
        event.occurredAt());
  }

  /** Khoá bài trước khi đọc bất cứ gì; false nếu event này đã xử lý. */
  private boolean first(UUID postId, PostEventCommand event) {
    notifications.lockPost(postId);
    return inbox.markReceived(event.eventId());
  }

  private boolean deleted(UUID commentId) {
    return commentId != null && marks.isDeleted(commentId);
  }

  /** Người gọi đã giữ khoá chuông của người nhận, nên lần chặn đang xử lý không chen vào được. */
  private List<BellChange> tell(
      UserId recipient, Deed deed, UserId actor, UUID eventId, Instant at) {
    if (history.isBeforeCutOff(actor, recipient, at.minus(Deed.BLOCK_GRACE))) {
      return List.of();
    }
    return notifications.join(recipient, deed, sourceKey(eventId), actor, at);
  }

  private static String sourceKey(UUID eventId) {
    return "post:" + eventId;
  }
}
