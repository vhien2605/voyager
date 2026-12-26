package vt.voyager.user_service.application.port.outbound;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import vt.voyager.user_service.domain.value.UserId;

/** Chỉ mục tìm người ở recommend-service. Chỉ trả mã; ai được thấy vẫn do service này quyết. */
public interface PeopleIndexPort {

  /**
   * Mã người khớp {@code foldedText} theo thứ tự, không có người trong {@code excluded}. Rỗng
   * ({@code Optional}) khi chỉ mục không trả lời được câu này: bên gọi dùng đường khác.
   */
  Optional<List<UserId>> search(
      String foldedText, Collection<UserId> excluded, long from, int size);
}
