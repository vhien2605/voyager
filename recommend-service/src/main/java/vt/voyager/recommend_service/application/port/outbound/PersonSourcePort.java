package vt.voyager.recommend_service.application.port.outbound;

import java.util.List;
import java.util.UUID;
import vt.voyager.recommend_service.application.dto.SourcePeople;
import vt.voyager.recommend_service.domain.aggregate.PersonCopy;

/** API nội bộ của user-service. Lỗi thì ném, không bao giờ trả thiếu. */
public interface PersonSourcePort {

  /** Người không còn nữa thì vắng trong kết quả. Tối đa 100 mã. */
  List<PersonCopy> lookup(List<UUID> ids);

  /** Theo mã User, sau {@code after} nếu có. */
  SourcePeople page(UUID after, int limit);
}
