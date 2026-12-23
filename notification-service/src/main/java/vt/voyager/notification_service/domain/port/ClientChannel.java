package vt.voyager.notification_service.domain.port;

import vt.voyager.notification_service.domain.value.CloseReason;

/** Đầu gửi tới một tab; mọi thao tác đều trả về ngay, không chờ mạng. */
public interface ClientChannel {
  String id();

  void send(String message);

  /** Trả false nếu lần ping trước chưa được trả lời. */
  boolean ping();

  /** Bỏ mọi tin đang chờ gửi rồi đóng. */
  void close(CloseReason reason);
}
