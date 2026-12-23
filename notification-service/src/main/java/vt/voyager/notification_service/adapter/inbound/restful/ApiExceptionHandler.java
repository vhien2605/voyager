package vt.voyager.notification_service.adapter.inbound.restful;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import vt.voyager.notification_service.domain.exception.InvalidFieldException;
import vt.voyager.notification_service.domain.exception.NotificationNotFoundException;
import vt.voyager.notification_service.domain.exception.TicketStoreUnavailableException;

@RestControllerAdvice
public class ApiExceptionHandler {

  @ExceptionHandler(InvalidFieldException.class)
  ProblemDetail invalidField(InvalidFieldException e) {
    var problem = problem(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", e.getMessage());
    problem.setProperty("field", e.getField());
    return problem;
  }

  @ExceptionHandler(NotificationNotFoundException.class)
  ProblemDetail notFound(NotificationNotFoundException e) {
    return problem(HttpStatus.NOT_FOUND, "NOT_FOUND", e.getMessage());
  }

  @ExceptionHandler(TicketStoreUnavailableException.class)
  ProblemDetail ticketStoreDown(TicketStoreUnavailableException e) {
    return problem(HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE", e.getMessage());
  }

  private static ProblemDetail problem(HttpStatus status, String code, String detail) {
    var problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setProperty("code", code);
    return problem;
  }
}
