package vt.voyager.community_service.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.HashtagStatusResponse;
import vt.voyager.community_service.application.port.inbound.HashtagModerationPort;

@Component
@RequiredArgsConstructor
public class HashtagModerationFacade {
  private final HashtagModerationPort moderation;
  private final TransactionTemplate transactions;

  public void hide(UUID moderator, String tag) {
    transactions.executeWithoutResult(status -> moderation.hide(moderator, tag));
  }

  public void show(UUID moderator, String tag) {
    transactions.executeWithoutResult(status -> moderation.show(moderator, tag));
  }

  public HashtagStatusResponse status(String tag) {
    return new HashtagStatusResponse(moderation.hidden(tag));
  }
}
