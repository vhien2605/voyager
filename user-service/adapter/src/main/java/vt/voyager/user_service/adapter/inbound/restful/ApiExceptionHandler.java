package vt.voyager.user_service.adapter.inbound.restful;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import vt.voyager.user_service.domain.exception.EmailAlreadyUsedException;
import vt.voyager.user_service.domain.exception.RevocationUnavailableException;

@RestControllerAdvice
public class ApiExceptionHandler {

  @ExceptionHandler(EmailAlreadyUsedException.class)
  ProblemDetail emailAlreadyUsed(EmailAlreadyUsedException e) {
    var problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    problem.setProperty("code", "EMAIL_ALREADY_USED");
    return problem;
  }

  @ExceptionHandler(RevocationUnavailableException.class)
  ProblemDetail revocationUnavailable(RevocationUnavailableException e) {
    var problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
    problem.setProperty("code", "DEPENDENCY_UNAVAILABLE");
    return problem;
  }
}
