package vt.voyager.trip_service.domain.exception;

/** Service phụ thuộc lỗi hoặc chậm khi thao tác cần nó (FR-016); trả 503. */
public class DependencyUnavailableException extends RuntimeException {
  public DependencyUnavailableException(String dependency, Throwable cause) {
    super(dependency + " không dùng được", cause);
  }
}
