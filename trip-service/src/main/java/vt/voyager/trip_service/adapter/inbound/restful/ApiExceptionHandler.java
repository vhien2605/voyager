package vt.voyager.trip_service.adapter.inbound.restful;

import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import vt.voyager.trip_service.domain.exception.DependencyUnavailableException;
import vt.voyager.trip_service.domain.exception.ForbiddenException;
import vt.voyager.trip_service.domain.exception.InvalidInputException;
import vt.voyager.trip_service.domain.exception.NotFoundException;
import vt.voyager.trip_service.domain.exception.RuleViolationException;
import vt.voyager.trip_service.domain.exception.StaleRevisionException;
import vt.voyager.trip_service.domain.value.FieldError;

/** Lỗi trả {@code application/problem+json} có {@code code}, không lộ stack trace. */
@RestControllerAdvice
public class ApiExceptionHandler {

  @ExceptionHandler(InvalidInputException.class)
  ProblemDetail invalid(InvalidInputException e) {
    return validation(e.errors());
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ProblemDetail unreadable(HttpMessageNotReadableException e) {
    return validation(List.of(new FieldError("body", "UNREADABLE")));
  }

  /** Id trong path sai dạng thì như không có (404); tham số query sai dạng thì 400. */
  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  ProblemDetail mismatch(MethodArgumentTypeMismatchException e) {
    return switch (e.getName()) {
      case "tripId" -> problem(HttpStatus.NOT_FOUND, "TRIP_NOT_FOUND");
      case "activityId" -> problem(HttpStatus.NOT_FOUND, "ACTIVITY_NOT_FOUND");
      case "invitationId" -> problem(HttpStatus.NOT_FOUND, "INVITATION_NOT_FOUND");
      case "userId" -> problem(HttpStatus.NOT_FOUND, "MEMBER_NOT_FOUND");
      case "number" -> problem(HttpStatus.NOT_FOUND, "VERSION_NOT_FOUND");
      default -> validation(List.of(new FieldError(e.getName(), "INVALID")));
    };
  }

  @ExceptionHandler(MissingIfMatchException.class)
  ProblemDetail missingIfMatch(MissingIfMatchException e) {
    return problem(HttpStatus.PRECONDITION_REQUIRED, "PRECONDITION_REQUIRED");
  }

  @ExceptionHandler(MissingRequestHeaderException.class)
  ProblemDetail missingHeader(MissingRequestHeaderException e) {
    return validation(List.of(new FieldError(e.getHeaderName(), "REQUIRED")));
  }

  @ExceptionHandler(NotFoundException.class)
  ProblemDetail notFound(NotFoundException e) {
    return problem(HttpStatus.NOT_FOUND, e.code());
  }

  @ExceptionHandler(NoResourceFoundException.class)
  ProblemDetail noResource(NoResourceFoundException e) {
    return problem(HttpStatus.NOT_FOUND, "NOT_FOUND");
  }

  @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
  ProblemDetail method(HttpRequestMethodNotSupportedException e) {
    return problem(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED");
  }

  @ExceptionHandler(ForbiddenException.class)
  ProblemDetail forbidden(ForbiddenException e) {
    return problem(HttpStatus.FORBIDDEN, "FORBIDDEN");
  }

  @ExceptionHandler(RuleViolationException.class)
  ProblemDetail rule(RuleViolationException e) {
    var status =
        e.kind() == RuleViolationException.Kind.CONFLICT
            ? HttpStatus.CONFLICT
            : HttpStatus.UNPROCESSABLE_CONTENT;
    var problem = problem(status, e.code());
    e.details().forEach(problem::setProperty);
    return problem;
  }

  @ExceptionHandler(StaleRevisionException.class)
  ProblemDetail stale(StaleRevisionException e) {
    var problem = problem(HttpStatus.PRECONDITION_FAILED, "STALE_REVISION");
    problem.setProperty("currentRevision", e.currentRevision());
    return problem;
  }

  @ExceptionHandler(DependencyUnavailableException.class)
  ProblemDetail dependency(DependencyUnavailableException e) {
    return problem(HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE");
  }

  private static ProblemDetail validation(List<FieldError> errors) {
    var problem = problem(HttpStatus.BAD_REQUEST, "VALIDATION");
    problem.setProperty(
        "errors",
        errors.stream().map(f -> Map.of("field", f.field(), "code", f.code())).toList());
    return problem;
  }

  static ProblemDetail problem(HttpStatus status, String code) {
    var problem = ProblemDetail.forStatus(status);
    problem.setProperty("code", code);
    return problem;
  }
}
