package vt.voyager.notification_service.domain.port;

import java.util.Collection;
import java.util.Map;
import vt.voyager.notification_service.domain.value.Person;
import vt.voyager.notification_service.domain.value.UserId;

public interface UserDirectoryPort {
  /**
   * Người không tồn tại hoặc bị khoá thì không có trong kết quả.
   *
   * @throws vt.voyager.notification_service.domain.exception.DirectoryUnavailableException khi không hỏi được
   */
  Map<UserId, Person> find(Collection<UserId> users);
}
