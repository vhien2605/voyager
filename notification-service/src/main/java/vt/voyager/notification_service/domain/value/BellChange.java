package vt.voyager.notification_service.domain.value;

import java.util.List;

/**
 * Chuông của một người vừa đổi; {@code created} là dòng cần đẩy xuống, null khi không có. {@code
 * merged}: một việc của bài được gộp vào dòng đã có.
 */
public record BellChange(UserId recipient, Long created, List<Long> removed, boolean merged) {

  public BellChange(UserId recipient, Long created, List<Long> removed) {
    this(recipient, created, removed, false);
  }
}
