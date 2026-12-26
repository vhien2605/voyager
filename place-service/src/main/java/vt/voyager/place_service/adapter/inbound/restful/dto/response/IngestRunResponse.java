package vt.voyager.place_service.adapter.inbound.restful.dto.response;

import java.util.LinkedHashMap;
import java.util.Map;
import vt.voyager.place_service.domain.value.IngestRun;
import vt.voyager.place_service.domain.value.SkipReason;

/** Hợp đồng JSON của một Ingest Run (03-design.md, bảng operation). */
public record IngestRunResponse(
    String id,
    String province,
    String status,
    String stage,
    String sourceDate,
    String sourceMd5,
    String requestedAt,
    String startedAt,
    String finishedAt,
    String error,
    Counters counters) {

  public record Counters(
      long read,
      long created,
      long merged,
      long enriched,
      long ambiguous,
      long failed,
      Map<String, Long> skipped,
      long openingHoursUnparsed) {}

  public static IngestRunResponse of(IngestRun run) {
    var c = run.counters();
    var skipped = new LinkedHashMap<String, Long>();
    for (SkipReason reason : SkipReason.values()) {
      skipped.put(reason.name(), c.skipped().get(reason));
    }
    return new IngestRunResponse(
        run.id().toString(),
        run.province(),
        run.status().name(),
        run.stage().name(),
        text(run.sourceDate()),
        run.sourceMd5(),
        text(run.requestedAt()),
        text(run.startedAt()),
        text(run.finishedAt()),
        run.error(),
        new Counters(
            c.read(),
            c.created(),
            c.merged(),
            c.enriched(),
            c.ambiguous(),
            c.failed(),
            skipped,
            c.openingHoursUnparsed()));
  }

  private static String text(Object value) {
    return value == null ? null : value.toString();
  }
}
