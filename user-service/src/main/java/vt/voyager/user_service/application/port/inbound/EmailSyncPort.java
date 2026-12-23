package vt.voyager.user_service.application.port.inbound;

import vt.voyager.user_service.application.dto.SyncEmailCommand;

public interface EmailSyncPort {
  /**
   * Đưa email đã lưu theo Keycloak; gọi ngoài giao dịch. Trả email nên dùng nếu phải tạo hồ sơ.
   */
  String syncEmail(SyncEmailCommand command);
}
