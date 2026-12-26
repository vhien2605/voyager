package vt.voyager.place_service.adapter.configuration;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vt.voyager.place_service.adapter.ApiTestSupport;

/** TC-028, NFR-004: cấu hình test không trỏ tới máy chủ ngoài; token được trim và kiểm độ dài. */
class IngestPropertiesTest extends ApiTestSupport {
  @Autowired IngestProperties ingest;

  @Test
  void testProfileNeverPointsToExternalHosts() {
    assertThat(ingest.downloadUrl()).startsWith("http://127.0.0.1:").doesNotContain("geofabrik.de");
    assertThat(ingest.enabled()).isFalse();
    assertThat(ingest.matchDistanceM()).isEqualTo(150);
    assertThat(ingest.similarNameThreshold()).isEqualTo(0.6);
    assertThat(ingest.staleAfter()).isEqualTo(Duration.ofMinutes(10));
    assertThat(ingest.pollInterval()).isEqualTo(Duration.ofSeconds(15));
  }

  @Test
  void tokenIsTrimmedAndMustHaveThirtyTwoCharacters() {
    String token = "a".repeat(32);
    assertThat(props(" " + token + " ", null).effectiveToken()).isEqualTo(token);
    assertThat(props("a".repeat(31), null).effectiveToken()).isNull();
    assertThat(props(null, null).effectiveToken()).isNull();
    assertThat(props("", null).hasSourceFile()).isFalse();
  }

  @Test
  void userAgentCarriesTheContactWhenSet() {
    assertThat(props(null, null).userAgent()).isEqualTo("Voyager/1.0 (place-ingest)");
    assertThat(props(null, " ").userAgent()).isEqualTo("Voyager/1.0 (place-ingest)");
    assertThat(props(null, "ops@example.org").userAgent())
        .isEqualTo("Voyager/1.0 (place-ingest; +ops@example.org)");
  }

  private static IngestProperties props(String token, String contact) {
    return new IngestProperties(
        true, token, Duration.ofSeconds(15), Duration.ofMinutes(10), "http://127.0.0.1:9/x", "w",
        " ", 150, 0.6, contact);
  }
}
