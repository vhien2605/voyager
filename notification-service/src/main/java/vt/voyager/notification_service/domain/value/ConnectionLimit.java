package vt.voyager.notification_service.domain.value;

/** Mỗi người được mở tối đa 10 kết nối cùng lúc. */
public final class ConnectionLimit {
  private static final int PER_USER = 10;

  private ConnectionLimit() {}

  public static boolean allows(int open) {
    return open < PER_USER;
  }
}
