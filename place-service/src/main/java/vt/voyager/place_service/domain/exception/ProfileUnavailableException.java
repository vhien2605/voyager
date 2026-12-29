package vt.voyager.place_service.domain.exception;

/** Không xem được hồ sơ, dù vì lý do gì. */
public class ProfileUnavailableException extends RuntimeException {
  public ProfileUnavailableException() {
    super("Hồ sơ không xem được");
  }
}
