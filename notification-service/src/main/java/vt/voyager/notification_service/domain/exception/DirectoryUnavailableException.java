package vt.voyager.notification_service.domain.exception;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import vt.voyager.notification_service.domain.value.Person;
import vt.voyager.notification_service.domain.value.UserId;

/** Không hỏi được user-service. */
public class DirectoryUnavailableException extends RuntimeException {
  private final transient Map<UserId, Person> found;
  private final transient List<UserId> unasked;

  public DirectoryUnavailableException(Throwable cause) {
    this(cause, Map.of(), List.of());
  }

  public DirectoryUnavailableException(
      Throwable cause, Map<UserId, Person> found, Collection<UserId> unasked) {
    super("Chưa lấy được thông tin người dùng", cause);
    this.found = Map.copyOf(found);
    this.unasked = List.copyOf(unasked);
  }

  /** Những người đã biết được trước khi lỗi. */
  public Map<UserId, Person> found() {
    return found;
  }

  /** Những người chưa hỏi được; người đã biết là không có thì không nằm ở đây. */
  public List<UserId> unasked() {
    return unasked;
  }
}
