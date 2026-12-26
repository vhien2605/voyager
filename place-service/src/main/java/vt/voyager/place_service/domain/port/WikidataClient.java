package vt.voyager.place_service.domain.port;

import java.util.Map;
import java.util.Set;
import vt.voyager.place_service.domain.value.WikidataEntity;

/**
 * Wikidata Query Service (ADR-016). Một lời gọi cho cả lô mã Q; mã không có trong kết quả thì
 * Wikidata không có nhãn hay mô tả tiếng Việt cho nó.
 *
 * @throws vt.voyager.place_service.domain.exception.WikidataRateLimitedException khi 429 hoặc 503
 * @throws vt.voyager.place_service.domain.exception.WikidataUnavailableException khi lỗi khác
 */
public interface WikidataClient {
  Map<String, WikidataEntity> fetch(Set<String> qids);
}
