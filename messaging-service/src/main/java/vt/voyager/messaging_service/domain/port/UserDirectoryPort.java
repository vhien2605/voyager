package vt.voyager.messaging_service.domain.port;

import java.util.Collection;
import java.util.Map;
import vt.voyager.messaging_service.domain.value.Person;
import vt.voyager.messaging_service.domain.value.UserId;

public interface UserDirectoryPort {
  /** Người bị khoá, không tồn tại hoặc chưa hỏi được thì không có trong kết quả; không ném lỗi. */
  Map<UserId, Person> find(Collection<UserId> users);

  /**
   * Như {@link #find}, nhưng ai vắng mặt trong kết quả chắc chắn là bị khoá hoặc không tồn tại.
   *
   * @throws vt.voyager.messaging_service.domain.exception.DependencyUnavailableException khi còn
   *     người chưa hỏi được
   */
  Map<UserId, Person> require(Collection<UserId> users);
}
