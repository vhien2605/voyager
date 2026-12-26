package vt.voyager.place_service.domain.value;

/** Mốc của Ingest Run; chạy lại thì đi tiếp từ mốc đã ghi (ADR-010). */
public enum IngestStage {
  DOWNLOAD,
  SCAN,
  MERGE,
  DONE
}
