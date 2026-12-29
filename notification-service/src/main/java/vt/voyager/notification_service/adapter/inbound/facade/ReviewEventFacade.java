package vt.voyager.notification_service.adapter.inbound.facade;

import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.notification_service.application.port.inbound.ReviewEventPort;

/** Mỗi event một giao dịch: ghi inbox và dòng chuông cùng lúc; đẩy tin sau khi commit. */
@Component
@RequiredArgsConstructor
public class ReviewEventFacade {
  private final ReviewEventPort events;
  private final TransactionTemplate transactions;
  private final RealtimeFacade realtime;

  public void removed(
      UUID event, Instant at, UUID recipient, UUID place, String placeName, Instant reviewAt) {
    realtime.announce(
        transactions.execute(
            status -> events.removed(event, at, recipient, place, placeName, reviewAt)));
  }
}
