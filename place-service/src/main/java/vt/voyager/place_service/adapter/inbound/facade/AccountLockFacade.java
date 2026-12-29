package vt.voyager.place_service.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.place_service.application.port.inbound.AccountLockPort;
import vt.voyager.place_service.domain.value.UserId;

@Component
@RequiredArgsConstructor
public class AccountLockFacade {
  private final AccountLockPort accounts;
  private final TransactionTemplate tx;

  /** Hỏi user-service trước, rồi mới mở giao dịch. */
  public void recheck(UUID user) {
    var id = new UserId(user);
    boolean locked = accounts.isLocked(id);
    tx.executeWithoutResult(status -> accounts.apply(id, locked));
  }

  public void sweep() {
    accounts.sweep();
  }
}
