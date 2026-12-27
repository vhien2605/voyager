package vt.voyager.trip_service.domain.exception;

import java.util.Map;

/**
 * Vi phạm một luật nghiệp vụ. {@link Kind#CONFLICT} là xung đột với trạng thái hiện tại (409),
 * {@link Kind#UNPROCESSABLE} là dữ liệu đúng dạng nhưng không làm được (422). {@code details} đi
 * thẳng vào body lỗi.
 */
public class RuleViolationException extends RuntimeException {
  public enum Kind {
    CONFLICT,
    UNPROCESSABLE
  }

  private final Kind kind;
  private final String code;
  private final Map<String, Object> details;

  public RuleViolationException(Kind kind, String code, Map<String, Object> details) {
    super(code);
    this.kind = kind;
    this.code = code;
    this.details = Map.copyOf(details);
  }

  public static RuleViolationException conflict(String code) {
    return new RuleViolationException(Kind.CONFLICT, code, Map.of());
  }

  public static RuleViolationException unprocessable(String code) {
    return new RuleViolationException(Kind.UNPROCESSABLE, code, Map.of());
  }

  public Kind kind() {
    return kind;
  }

  public String code() {
    return code;
  }

  public Map<String, Object> details() {
    return details;
  }
}
