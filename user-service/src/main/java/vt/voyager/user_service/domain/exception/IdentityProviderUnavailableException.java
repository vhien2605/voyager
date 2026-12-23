package vt.voyager.user_service.domain.exception;

public class IdentityProviderUnavailableException extends RuntimeException {
  public IdentityProviderUnavailableException(Throwable cause) {
    super("Keycloak đang không dùng được", cause);
  }
}
