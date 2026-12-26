package vt.voyager.recommend_service.adapter.inbound.restful;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import vt.voyager.recommend_service.domain.exception.InvalidFieldException;
import vt.voyager.recommend_service.domain.exception.SearchUnavailableException;

@Slf4j
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

  /** Lỗi 400 do Spring phát hiện (sai kiểu tham số, body hỏng, @Valid) cũng mang code. */
  @Override
  protected ResponseEntity<Object> handleExceptionInternal(
      Exception e, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    var response = super.handleExceptionInternal(e, body, headers, status, request);
    if (response != null
        && status.value() == HttpStatus.BAD_REQUEST.value()
        && response.getBody() instanceof ProblemDetail problem) {
      problem.setProperty("code", "VALIDATION_FAILED");
    }
    return response;
  }

  @ExceptionHandler(InvalidFieldException.class)
  ProblemDetail invalidField(InvalidFieldException e) {
    var problem = problem(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", e.getMessage());
    problem.setProperty("field", e.getField());
    return problem;
  }

  @ExceptionHandler(SearchUnavailableException.class)
  ProblemDetail searchDown(SearchUnavailableException e) {
    if (e.getCause() != null) {
      log.warn("Tìm kiếm chưa trả lời: {}", e.getCause().getClass().getSimpleName());
    }
    return problem(HttpStatus.SERVICE_UNAVAILABLE, "SEARCH_UNAVAILABLE", e.getMessage());
  }

  private static ProblemDetail problem(HttpStatus status, String code, String detail) {
    var problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setProperty("code", code);
    return problem;
  }
}
