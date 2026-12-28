package vt.voyager.place_service.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.place_service.application.port.inbound.ReviewModerationPort;
import vt.voyager.place_service.domain.value.ReviewId;
import vt.voyager.place_service.domain.value.UserId;

@Component
@RequiredArgsConstructor
public class ReviewModerationFacade {
  private final ReviewModerationPort moderation;
  private final TransactionTemplate tx;

  public void remove(UUID moderator, UUID reviewId, long version) {
    tx.executeWithoutResult(
        status -> moderation.remove(new UserId(moderator), new ReviewId(reviewId), version));
  }
}
