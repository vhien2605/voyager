package vt.voyager.place_service.domain.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.place_service.domain.value.IngestCounters;
import vt.voyager.place_service.domain.value.IngestRun;
import vt.voyager.place_service.domain.value.IngestStage;
import vt.voyager.place_service.domain.value.IngestStatus;
import vt.voyager.place_service.domain.value.PbfFile;

/** Hàng đợi Ingest Run (ADR-010). */
public interface IngestRunRepository {
  /** Chèn run {@code PENDING}; đã có run hoạt động thì ném {@code IngestRunActiveException}. */
  IngestRun insertPending(UUID id, String province, Instant now);

  Optional<UUID> activeRun(String province);

  /**
   * Nhận một run {@code PENDING}, hoặc {@code RUNNING} có heartbeat trước {@code staleBefore}, và
   * đặt nó {@code RUNNING} với heartbeat {@code now}.
   */
  Optional<IngestRun> claimNext(Instant now, Instant staleBefore);

  void recordSource(UUID id, PbfFile file);

  void updateStage(UUID id, IngestStage stage, IngestCounters counters, Instant now);

  void heartbeat(UUID id, Instant now);

  void finish(UUID id, IngestStatus status, String error, IngestCounters counters, Instant now);

  Optional<IngestRun> findById(UUID id);
}
