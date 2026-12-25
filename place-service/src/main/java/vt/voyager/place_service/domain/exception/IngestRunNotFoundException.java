package vt.voyager.place_service.domain.exception;

public class IngestRunNotFoundException extends RuntimeException {
  public IngestRunNotFoundException() {
    super("Không tìm thấy Ingest Run");
  }
}
