package vt.voyager.place_service.domain.port;

import java.util.Map;
import java.util.Set;
import vt.voyager.place_service.domain.value.CommonsFile;
import vt.voyager.place_service.domain.value.CommonsFileName;

/**
 * Đọc metadata file Commons theo lô (ADR-019). Kết quả dùng đúng khoá được hỏi; file không tồn tại
 * thì vắng mặt. 429/503 ném {@code CommonsRateLimitedException}, lỗi khác ném {@code
 * CommonsUnavailableException}.
 */
public interface CommonsClient {
  Map<CommonsFileName, CommonsFile> fetch(Set<CommonsFileName> files);
}
