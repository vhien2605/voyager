package vt.voyager.community_service.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.community_service.application.port.inbound.ModerationPort;

@Component
@RequiredArgsConstructor
public class ModerationFacade {
  private final ModerationPort moderation;
  private final TransactionTemplate transactions;

  public void removePost(UUID moderator, UUID postId) {
    var viewer = moderation.authorizePost(moderator, postId);
    transactions.executeWithoutResult(status -> moderation.removePost(viewer, postId));
  }

  public void removeComment(UUID moderator, UUID commentId) {
    var checked = moderation.authorizeComment(moderator, commentId);
    transactions.executeWithoutResult(status -> moderation.removeComment(checked));
  }
}
