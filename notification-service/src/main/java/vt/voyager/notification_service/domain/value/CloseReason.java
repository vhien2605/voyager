package vt.voyager.notification_service.domain.value;

/** Mã đóng WebSocket để client biết nên làm gì tiếp. */
public enum CloseReason {
  REVOKED(4401),
  UNVERIFIABLE(4503),
  TOO_MANY(4429),
  TOO_SLOW(1013),
  UNRESPONSIVE(1001);

  private final int code;

  CloseReason(int code) {
    this.code = code;
  }

  public int code() {
    return code;
  }
}
