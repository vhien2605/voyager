package vt.voyager.messaging_service.domain.exception;

/** Không hỏi được user-service mà không thể làm tiếp nếu thiếu câu trả lời. */
public class DependencyUnavailableException extends RuntimeException {
  public DependencyUnavailableException(Throwable cause) {
    super("Chưa kiểm tra được, hãy thử lại", cause);
  }
}
