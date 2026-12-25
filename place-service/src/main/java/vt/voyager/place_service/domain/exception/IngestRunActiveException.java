package vt.voyager.place_service.domain.exception;

import java.util.UUID;

/** Province đã có một Ingest Run đang chờ hoặc đang chạy (EC-003). */
public class IngestRunActiveException extends RuntimeException {
  private final UUID activeRunId;

  public IngestRunActiveException(UUID activeRunId) {
    super("Province đang có Ingest Run hoạt động");
    this.activeRunId = activeRunId;
  }

  public UUID activeRunId() {
    return activeRunId;
  }
}
