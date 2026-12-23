package vt.voyager.notification_service.domain.value;

import java.util.List;

/** Chuông của một người vừa đổi; {@code created} là null khi không có dòng mới. */
public record BellChange(UserId recipient, Long created, List<Long> removed) {}
