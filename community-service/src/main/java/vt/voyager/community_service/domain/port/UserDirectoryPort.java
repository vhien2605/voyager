package vt.voyager.community_service.domain.port;

import java.util.Collection;
import java.util.Map;
import vt.voyager.community_service.domain.value.Person;
import vt.voyager.community_service.domain.value.UserId;

public interface UserDirectoryPort {
  /** Người bị khoá, không tồn tại hoặc chưa hỏi được thì không có trong kết quả; không ném lỗi. */
  Map<UserId, Person> find(Collection<UserId> users);
}
