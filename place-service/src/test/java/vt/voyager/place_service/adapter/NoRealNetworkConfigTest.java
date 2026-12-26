package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

/**
 * TC-016 (place-coverage, NFR-003): cấu hình test không trỏ tới dịch vụ ngoài thật nào, kể cả khi
 * máy dev có đặt key hay endpoint thật trong biến môi trường.
 */
class NoRealNetworkConfigTest extends ApiTestSupport {
  static final List<String> REAL_HOSTS =
      List.of("wikimedia.org", "wikidata.org", "googleapis.com", "geofabrik.de");

  @Autowired Environment env;

  @Test
  void everyOutboundEndpointPointsAtThisMachine() {
    for (String key :
        List.of(
            "voyager.commons.endpoint",
            "voyager.wikidata.endpoint",
            "voyager.google.base-url",
            "voyager.ingest.download-url")) {
      String value = env.getProperty(key);
      assertThat(value).as(key).isNotBlank();
      String host = URI.create(value).getHost();
      assertThat(host).as(key).isIn("127.0.0.1", "localhost");
      assertThat(REAL_HOSTS).as(key).noneMatch(host::endsWith);
    }
  }
}
