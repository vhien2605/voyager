package vt.voyager.trip_service.domain.exception;

import java.util.List;
import vt.voyager.trip_service.domain.value.FieldError;

/** Dữ liệu người dùng nhập sai; trả 400 {@code VALIDATION} kèm {@code errors}. */
public class InvalidInputException extends RuntimeException {
  private final List<FieldError> errors;

  public InvalidInputException(List<FieldError> errors) {
    super("Dữ liệu không hợp lệ: " + errors);
    this.errors = List.copyOf(errors);
  }

  public InvalidInputException(String field, String code) {
    this(List.of(new FieldError(field, code)));
  }

  public List<FieldError> errors() {
    return errors;
  }
}
