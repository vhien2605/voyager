package vt.voyager.notification_service.adapter.inbound.facade;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.notification_service.application.dto.PostEventCommand;
import vt.voyager.notification_service.application.port.inbound.PostEventPort;
import vt.voyager.notification_service.domain.value.ContentKind;
import vt.voyager.notification_service.domain.value.NoticeReason;

/** Mỗi event một giao dịch: ghi inbox và thay đổi chuông cùng lúc; đẩy tin sau khi commit. */
@Component
@RequiredArgsConstructor
public class PostEventFacade {
  private final PostEventPort events;
  private final TransactionTemplate transactions;
  private final RealtimeFacade realtime;

  public void reactionChanged(
      UUID event,
      Instant at,
      UUID post,
      UUID comment,
      UUID owner,
      UUID actor,
      boolean present,
      long revision) {
    apply(
        new PostEventCommand.ReactionChanged(
            event, at, post, comment, owner, actor, present, revision));
  }

  public void commentCreated(
      UUID event,
      Instant at,
      UUID post,
      UUID comment,
      UUID root,
      UUID actor,
      Map<UUID, NoticeReason> notices) {
    apply(new PostEventCommand.CommentCreated(event, at, post, comment, root, actor, notices));
  }

  public void commentsDeleted(UUID event, UUID post, List<UUID> comments) {
    apply(new PostEventCommand.CommentsDeleted(event, post, comments));
  }

  public void mentioned(
      UUID event, Instant at, UUID post, UUID comment, UUID actor, List<UUID> recipients) {
    apply(new PostEventCommand.Mentioned(event, at, post, comment, actor, recipients));
  }

  public void contentRemoved(
      UUID event, Instant at, UUID recipient, ContentKind kind, Instant contentAt) {
    apply(new PostEventCommand.ContentRemoved(event, at, recipient, kind, contentAt));
  }

  private void apply(PostEventCommand command) {
    realtime.announce(transactions.execute(status -> events.handle(command)));
  }
}
