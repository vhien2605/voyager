package vt.voyager.place_service.application.port.inbound;

/** Một lượt của job nạp: nhận và chạy tối đa một Ingest Run (ADR-010). */
public interface IngestWorkerPort {
  /** {@code true} nếu đã nhận một run. */
  boolean runOnce();
}
