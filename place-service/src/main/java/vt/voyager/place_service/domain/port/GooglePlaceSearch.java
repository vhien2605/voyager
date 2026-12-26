package vt.voyager.place_service.domain.port;

import java.util.List;
import vt.voyager.place_service.domain.value.SearchArea;

/**
 * Text Search IDs Only của Google Places (ADR-022): chỉ trả mã Place. 429/503 ném {@code
 * GoogleRateLimitedException}, lỗi khác ném {@code GoogleUnavailableException}.
 */
public interface GooglePlaceSearch {
  List<String> searchIds(String textQuery, SearchArea area, int pageSize);
}
