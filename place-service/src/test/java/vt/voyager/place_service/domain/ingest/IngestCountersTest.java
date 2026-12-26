package vt.voyager.place_service.domain.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.value.CandidateOutcome;
import vt.voyager.place_service.domain.value.IngestCounters;
import vt.voyager.place_service.domain.value.SkipReason;

/** FR-012: số đếm luôn có đủ các lý do bỏ qua; các bước chỉ thay phần của mình. */
class IngestCountersTest {

  @Test
  void stagesFillTheirOwnCounters() {
    var counters =
        IngestCounters.empty()
            .withScan(16, Map.of(SkipReason.NO_NAME, 1L), 2)
            .withOutcomes(Map.of(CandidateOutcome.CREATED, 4L, CandidateOutcome.MERGED, 3L))
            .withEnriched(5);
    assertThat(counters.read()).isEqualTo(16);
    assertThat(counters.skipped()).hasSize(SkipReason.values().length).containsEntry(SkipReason.NO_NAME, 1L)
        .containsEntry(SkipReason.OUT_OF_PROVINCE, 0L);
    assertThat(counters.created()).isEqualTo(4);
    assertThat(counters.merged()).isEqualTo(3);
    assertThat(counters.ambiguous()).isZero();
    assertThat(counters.failed()).isZero();
    assertThat(counters.enriched()).isEqualTo(5);
    assertThat(counters.openingHoursUnparsed()).isEqualTo(2);
  }
}
