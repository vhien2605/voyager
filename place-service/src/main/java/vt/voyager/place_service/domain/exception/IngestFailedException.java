package vt.voyager.place_service.domain.exception;

/**
 * Ingest Run thất bại với một mã ổn định ({@code DOWNLOAD_FAILED}, {@code CHECKSUM_MISMATCH},
 * {@code PBF_UNREADABLE}, {@code BOUNDARY_INCOMPLETE}); {@code error} của run bắt đầu bằng mã này.
 */
public class IngestFailedException extends RuntimeException {
  private final String code;

  public IngestFailedException(String code, String message) {
    super(message);
    this.code = code;
  }

  public IngestFailedException(String code, String message, Throwable cause) {
    super(message, cause);
    this.code = code;
  }

  public String code() {
    return code;
  }
}
