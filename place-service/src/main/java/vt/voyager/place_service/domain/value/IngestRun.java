package vt.voyager.place_service.domain.value;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** Một lần nạp dữ liệu OSM cho một Province (ADR-010). */
public record IngestRun(
    UUID id,
    String province,
    IngestStatus status,
    IngestStage stage,
    String sourcePath,
    LocalDate sourceDate,
    String sourceMd5,
    IngestCounters counters,
    String error,
    Instant requestedAt,
    Instant startedAt,
    Instant finishedAt,
    Instant heartbeatAt) {
  public IngestRun {
    Objects.requireNonNull(id);
    Objects.requireNonNull(province);
    Objects.requireNonNull(status);
    Objects.requireNonNull(stage);
    Objects.requireNonNull(counters);
  }
}
