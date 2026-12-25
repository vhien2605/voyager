package vt.voyager.place_service.domain.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.exception.WikidataRateLimitedException;
import vt.voyager.place_service.domain.value.WikidataEntity;

/** RULE-09 cho dữ liệu Wikidata và mốc thử lại của ADR-016. */
class WikidataEntityTest {
  @Test
  void dropsControlCharactersAndBlankValues() {
    var entity = new WikidataEntity("  Cầu\u0000 Rồng\n", " \t ");
    assertThat(entity.labelVi()).isEqualTo("Cầu  Rồng");
    assertThat(entity.descriptionVi()).isNull();
  }

  @Test
  void cutsToTheColumnLimits() {
    var entity = new WikidataEntity("a".repeat(250), "b".repeat(2_500));
    assertThat(entity.labelVi()).hasSize(200);
    assertThat(entity.descriptionVi()).hasSize(2_000);
  }

  @Test
  void aRetryMomentInThePastMeansNow() {
    Instant now = Instant.parse("2026-12-26T01:00:00Z");
    assertThat(new WikidataRateLimitedException(429, null, now.minusSeconds(5)).retryAt(now)).isEqualTo(now);
    assertThat(new WikidataRateLimitedException(429, Duration.ofSeconds(-3), null).retryAt(now)).isEqualTo(now);
  }
}
