package vt.voyager.user_service.adapter.inbound.facade;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.user_service.application.port.inbound.CredentialChangePort;

@Component
@RequiredArgsConstructor
public class CredentialChangeFacade {
  private final CredentialChangePort credentialChanges;

  public void revokeTokensIssuedBeforePasswordChanges() {
    credentialChanges.revokeTokensIssuedBeforePasswordChanges();
  }

  public void revokeSessionsLoggedOut() {
    credentialChanges.revokeSessionsLoggedOut();
  }
}
