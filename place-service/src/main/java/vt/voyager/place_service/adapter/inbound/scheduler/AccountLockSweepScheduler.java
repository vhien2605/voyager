package vt.voyager.place_service.adapter.inbound.scheduler;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vt.voyager.place_service.adapter.inbound.facade.AccountLockFacade;

/** Vớt event khoá tài khoản bị mất (ADR-002). */
@Component
@RequiredArgsConstructor
public class AccountLockSweepScheduler {
  private final AccountLockFacade accounts;

  @Scheduled(
      scheduler = "reviewTaskScheduler",
      initialDelayString = "${voyager.accounts.sweep-interval}",
      fixedDelayString = "${voyager.accounts.sweep-interval}")
  public void sweep() {
    accounts.sweep();
  }
}
