package vt.voyager.recommend_service.application.port.outbound;

import java.util.List;
import java.util.UUID;
import vt.voyager.recommend_service.application.dto.PeopleQuery;

public interface PersonMatchPort {

  /**
   * Người có tên chứa, hoặc username bắt đầu bằng mẩu chữ; không có người bị khoá hay bị loại.
   * Username trùng hẳn đứng đầu, rồi theo tên, rồi theo mã.
   */
  List<UUID> match(PeopleQuery query);
}
