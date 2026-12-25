package vt.voyager.place_service.domain.value;

import java.util.EnumMap;
import java.util.Map;

/**
 * Số đếm của một Ingest Run (FR-012). {@code read} là số POI đã xét; {@code skipped} theo lý do.
 * {@code created}…{@code failed} đếm candidate theo kết quả gộp.
 */
public record IngestCounters(
    long read,
    long created,
    long merged,
    long enriched,
    long ambiguous,
    long failed,
    Map<SkipReason, Long> skipped,
    long openingHoursUnparsed) {

  public IngestCounters {
    var copy = new EnumMap<SkipReason, Long>(SkipReason.class);
    for (SkipReason reason : SkipReason.values()) {
      copy.put(reason, skipped.getOrDefault(reason, 0L));
    }
    skipped = Map.copyOf(copy);
  }

  public static IngestCounters empty() {
    return new IngestCounters(0, 0, 0, 0, 0, 0, Map.of(), 0);
  }

  public IngestCounters withScan(long read, Map<SkipReason, Long> skipped, long openingHoursUnparsed) {
    return new IngestCounters(read, created, merged, enriched, ambiguous, failed, skipped, openingHoursUnparsed);
  }

  public IngestCounters withOutcomes(Map<CandidateOutcome, Long> outcomes) {
    return new IngestCounters(
        read,
        outcomes.getOrDefault(CandidateOutcome.CREATED, 0L),
        outcomes.getOrDefault(CandidateOutcome.MERGED, 0L),
        enriched,
        outcomes.getOrDefault(CandidateOutcome.AMBIGUOUS, 0L),
        outcomes.getOrDefault(CandidateOutcome.FAILED, 0L),
        skipped,
        openingHoursUnparsed);
  }

  public IngestCounters withEnriched(long enriched) {
    return new IngestCounters(read, created, merged, enriched, ambiguous, failed, skipped, openingHoursUnparsed);
  }
}
