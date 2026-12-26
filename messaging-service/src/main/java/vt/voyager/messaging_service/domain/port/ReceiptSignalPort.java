package vt.voyager.messaging_service.domain.port;

import java.util.UUID;
import vt.voyager.messaging_service.domain.value.UserId;

public interface ReceiptSignalPort {
  /**
   * Con trỏ của thành viên này vừa tiến. Chỉ gọi sau khi thay đổi đã commit: báo sớm hơn thì lượt
   * gửi có thể đọc giá trị cũ và mất thay đổi.
   */
  void changed(UUID conversation, UserId member);
}
