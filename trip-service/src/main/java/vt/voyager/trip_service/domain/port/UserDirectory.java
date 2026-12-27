package vt.voyager.trip_service.domain.port;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import vt.voyager.trip_service.domain.value.Person;

/** Tên và ảnh từ user-service. Lỗi thì trả map rỗng: thành viên hiện không tên (FR-016). */
public interface UserDirectory {
  Map<UUID, Person> summaries(Set<UUID> ids);
}
