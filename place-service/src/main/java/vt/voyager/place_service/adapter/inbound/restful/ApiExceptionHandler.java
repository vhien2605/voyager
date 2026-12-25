package vt.voyager.place_service.adapter.inbound.restful;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import vt.voyager.place_service.domain.exception.InvalidPlaceInputException;
import vt.voyager.place_service.domain.exception.PlaceNotFoundException;

/** Lỗi trả dạng application/problem+json với thuộc tính code, không lộ stack trace. */
@RestControllerAdvice
public class ApiExceptionHandler {

  @ExceptionHandler(InvalidPlaceInputException.class)
  ProblemDetail invalidInput(InvalidPlaceInputException e) {
    return problem(HttpStatus.BAD_REQUEST, e.code(), e.getMessage());
  }

  @ExceptionHandler(PlaceNotFoundException.class)
  ProblemDetail notFound(PlaceNotFoundException e) {
    return problem(HttpStatus.NOT_FOUND, "PLACE_NOT_FOUND", e.getMessage());
  }

  private static ProblemDetail problem(HttpStatus status, String code, String detail) {
    var problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setProperty("code", code);
    return problem;
  }
}
