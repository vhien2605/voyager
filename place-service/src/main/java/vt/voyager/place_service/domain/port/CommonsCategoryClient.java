package vt.voyager.place_service.domain.port;

import java.util.List;
import java.util.Optional;
import vt.voyager.place_service.domain.value.CommonsCategoryName;
import vt.voyager.place_service.domain.value.CommonsFileName;

/**
 * Liệt kê file của một category Commons, mới trước, tối đa {@code limit} (ADR-024). Rỗng nghĩa là
 * category không tồn tại. Lỗi như {@link CommonsClient}.
 */
public interface CommonsCategoryClient {
  Optional<List<CommonsFileName>> categoryFiles(CommonsCategoryName category, int limit);
}
