package vt.voyager.community_service.domain.exception;

public class NothingToRetryException extends RuntimeException {
  public NothingToRetryException() {
    super("Không có gì để thử lại");
  }
}
