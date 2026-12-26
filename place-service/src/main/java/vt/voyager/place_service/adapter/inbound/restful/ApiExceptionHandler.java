package vt.voyager.place_service.adapter.inbound.restful;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import vt.voyager.place_service.domain.exception.IngestRunActiveException;
import vt.voyager.place_service.domain.exception.IngestRunNotFoundException;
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

  @ExceptionHandler(IngestRunNotFoundException.class)
  ProblemDetail ingestRunNotFound(IngestRunNotFoundException e) {
    return problem(HttpStatus.NOT_FOUND, "INGEST_RUN_NOT_FOUND", e.getMessage());
  }

  /** EC-003: body có {@code activeRunId} để người gọi theo dõi run đang chạy. */
  @ExceptionHandler(IngestRunActiveException.class)
  ProblemDetail ingestRunActive(IngestRunActiveException e) {
    var problem = problem(HttpStatus.CONFLICT, "INGEST_RUN_ACTIVE", e.getMessage());
    problem.setProperty("activeRunId", e.activeRunId() == null ? null : e.activeRunId().toString());
    return problem;
  }

  private static ProblemDetail problem(HttpStatus status, String code, String detail) {
    var problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setProperty("code", code);
    return problem;
  }
}
