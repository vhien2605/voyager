package vt.voyager.user_service.adapter.inbound.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vt.voyager.user_service.adapter.inbound.facade.CredentialChangeFacade;

/** Chu kỳ ngắn để thao tác trên trang Keycloak có hiệu lực trong 2 phút (TC-006, NFR-004). */
@Slf4j
@Component
@RequiredArgsConstructor
public class CredentialChangeJob {
  private final CredentialChangeFacade facade;

  @Scheduled(
      initialDelayString = "${voyager.keycloak.poll-interval}",
      fixedDelayString = "${voyager.keycloak.poll-interval}")
  public void run() {
    try {
      facade.revokeTokensIssuedBeforePasswordChanges();
    } catch (RuntimeException e) {
      log.warn("Chưa đọc được sự kiện đổi mật khẩu từ Keycloak: {}", e.getMessage());
    }
    // Tách riêng: việc trên lỗi không được chặn việc này.
    try {
      facade.revokeSessionsLoggedOut();
    } catch (RuntimeException e) {
      log.warn("Chưa đọc được sự kiện đăng xuất từ Keycloak: {}", e.getMessage());
    }
  }
}
