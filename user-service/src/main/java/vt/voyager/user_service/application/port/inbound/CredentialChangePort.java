package vt.voyager.user_service.application.port.inbound;

public interface CredentialChangePort {
  void revokeTokensIssuedBeforePasswordChanges();

  void revokeSessionsLoggedOut();
}
