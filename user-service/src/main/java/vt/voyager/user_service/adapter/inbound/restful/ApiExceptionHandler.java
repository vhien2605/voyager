package vt.voyager.user_service.adapter.inbound.restful;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import vt.voyager.user_service.domain.exception.EmailAlreadyUsedException;
import vt.voyager.user_service.domain.exception.InvalidFieldException;
import vt.voyager.user_service.domain.exception.ProfileNotFoundException;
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

  @ExceptionHandler(InvalidFieldException.class)
  ProblemDetail invalidField(InvalidFieldException e) {
    var problem = validationFailed(e.getMessage());
    problem.setProperty("field", e.getField());
    return problem;
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ProblemDetail unreadableBody(HttpMessageNotReadableException e) {
    return validationFailed("Không đọc được nội dung yêu cầu");
  }

  @ExceptionHandler(ProfileNotFoundException.class)
  ProblemDetail profileNotFound(ProfileNotFoundException e) {
    var problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    problem.setProperty("code", "NOT_FOUND");
    return problem;
  }

  private static ProblemDetail validationFailed(String detail) {
    var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
    problem.setProperty("code", "VALIDATION_FAILED");
    return problem;
  }
}
