package vt.voyager.place_service.adapter.inbound.restful;

import java.net.URI;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import vt.voyager.place_service.adapter.inbound.restful.controller.ReviewController;
import vt.voyager.place_service.adapter.inbound.restful.controller.ReviewPhotoController;
import vt.voyager.place_service.domain.exception.ContributorLockedException;
import vt.voyager.place_service.domain.exception.InvalidReviewException;
import vt.voyager.place_service.domain.exception.NotReviewAuthorException;
import vt.voyager.place_service.domain.exception.OwnReviewException;
import vt.voyager.place_service.domain.exception.ProfileAccessUnavailableException;
import vt.voyager.place_service.domain.exception.ProfileUnavailableException;
import vt.voyager.place_service.domain.exception.ReviewExistsException;
import vt.voyager.place_service.domain.exception.ReviewIdTakenException;
import vt.voyager.place_service.domain.exception.ReviewLimitException;
import vt.voyager.place_service.domain.exception.ReviewUnavailableException;
import vt.voyager.place_service.domain.exception.UploadMissingException;
import vt.voyager.place_service.domain.exception.UploadStorageUnavailableException;
import vt.voyager.place_service.domain.exception.VersionConflictException;
import vt.voyager.place_service.domain.exception.VoteLimitException;

/**
 * Lỗi của API đánh giá. Chỉ áp cho controller của đánh giá để thân lỗi của các API sẵn có giữ
 * nguyên; lỗi chung ({@code PLACE_NOT_FOUND}) vẫn do {@link ApiExceptionHandler}.
 */
@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = {ReviewController.class, ReviewPhotoController.class})
public class ReviewExceptionHandler extends ResponseEntityExceptionHandler {

  /** Lỗi 400 do Spring phát hiện (sai kiểu tham số, body hỏng, @Valid) cũng mang code. */
  @Override
  protected ResponseEntity<Object> handleExceptionInternal(
      Exception e, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    var response = super.handleExceptionInternal(e, body, headers, status, request);
    if (response != null
        && status.value() == HttpStatus.BAD_REQUEST.value()
        && response.getBody() instanceof ProblemDetail problem) {
      problem.setProperty("code", "VALIDATION_FAILED");
      if (e instanceof MethodArgumentNotValidException invalid
          && invalid.getBindingResult().getFieldError() != null) {
        problem.setProperty("field", invalid.getBindingResult().getFieldError().getField());
      }
    }
    return response;
  }

  @ExceptionHandler(InvalidReviewException.class)
  ProblemDetail invalid(InvalidReviewException e) {
    var problem = problem(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", e.getMessage());
    problem.setProperty("field", e.field());
    return problem;
  }

  @ExceptionHandler(ContributorLockedException.class)
  ProblemDetail locked(ContributorLockedException e) {
    return problem(HttpStatus.FORBIDDEN, "FORBIDDEN", e.getMessage());
  }

  @ExceptionHandler(NotReviewAuthorException.class)
  ProblemDetail notAuthor(NotReviewAuthorException e) {
    return problem(HttpStatus.FORBIDDEN, "NOT_REVIEW_AUTHOR", e.getMessage());
  }

  @ExceptionHandler(ReviewUnavailableException.class)
  ProblemDetail unavailable(ReviewUnavailableException e) {
    var problem = problem(HttpStatus.NOT_FOUND, "REVIEW_UNAVAILABLE", e.getMessage());
    // Mặc định Spring ghi đường dẫn đã gọi vào instance; đặt cố định để mọi thân 404 giống hệt nhau.
    problem.setInstance(URI.create("/api/reviews"));
    return problem;
  }

  @ExceptionHandler(OwnReviewException.class)
  ProblemDetail ownReview(OwnReviewException e) {
    return problem(HttpStatus.FORBIDDEN, "OWN_REVIEW", e.getMessage());
  }

  @ExceptionHandler(VoteLimitException.class)
  ProblemDetail voteLimit(VoteLimitException e) {
    var problem = problem(HttpStatus.TOO_MANY_REQUESTS, "VOTE_LIMIT", e.getMessage());
    problem.setProperty("retryAt", e.retryAt());
    return problem;
  }

  @ExceptionHandler(ProfileUnavailableException.class)
  ProblemDetail profile(ProfileUnavailableException e) {
    return problem(HttpStatus.NOT_FOUND, "PROFILE_UNAVAILABLE", e.getMessage());
  }

  @ExceptionHandler(ProfileAccessUnavailableException.class)
  ProblemDetail profileUnknown(ProfileAccessUnavailableException e) {
    return problem(
        HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE", "Dịch vụ tạm thời gián đoạn");
  }

  @ExceptionHandler(ReviewExistsException.class)
  ProblemDetail exists(ReviewExistsException e) {
    return problem(HttpStatus.CONFLICT, "REVIEW_EXISTS", e.getMessage());
  }

  @ExceptionHandler(VersionConflictException.class)
  ProblemDetail versionConflict(VersionConflictException e) {
    return problem(HttpStatus.CONFLICT, "VERSION_CONFLICT", e.getMessage());
  }

  @ExceptionHandler(UploadMissingException.class)
  ProblemDetail uploadMissing(UploadMissingException e) {
    return problem(HttpStatus.CONFLICT, "UPLOAD_MISSING", e.getMessage());
  }

  @ExceptionHandler(UploadStorageUnavailableException.class)
  ProblemDetail storageDown(UploadStorageUnavailableException e) {
    log.warn("Kho file chưa trả lời: {}", e.getCause().getClass().getSimpleName());
    return problem(
        HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE", "Dịch vụ tạm thời gián đoạn");
  }

  @ExceptionHandler(ReviewLimitException.class)
  ProblemDetail limit(ReviewLimitException e) {
    var problem = problem(HttpStatus.TOO_MANY_REQUESTS, "REVIEW_LIMIT", e.getMessage());
    problem.setProperty("retryAt", e.retryAt());
    return problem;
  }

  /** Chờ khoá quá 2 giây, đụng ràng buộc unique, hay mã của người khác: gửi lại là an toàn. */
  @ExceptionHandler({
    ConcurrencyFailureException.class,
    DuplicateKeyException.class,
    ReviewIdTakenException.class
  })
  ProblemDetail conflict(RuntimeException e) {
    return problem(HttpStatus.CONFLICT, "CONFLICT", "Đang có thao tác khác, hãy thử lại");
  }

  /** Spring không dịch 55P03 (quá {@code lock_timeout}) thành lỗi đồng thời. */
  @ExceptionHandler(UncategorizedSQLException.class)
  ProblemDetail lockTimeout(UncategorizedSQLException e) {
    return "55P03".equals(e.getSQLException().getSQLState()) ? conflict(e) : databaseDown(e);
  }

  @ExceptionHandler({DataAccessException.class, TransactionException.class})
  ProblemDetail databaseDown(RuntimeException e) {
    // Cả lỗi ràng buộc: thông điệp của PostgreSQL chép nguyên dòng đang ghi nên không được ra log.
    // Một dòng, không stack trace và không thông điệp (có thể chứa dữ liệu).
    log.warn("Database chưa trả lời: {}", e.getClass().getSimpleName());
    return problem(
        HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE", "Dịch vụ tạm thời gián đoạn");
  }

  private static ProblemDetail problem(HttpStatus status, String code, String detail) {
    var problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setProperty("code", code);
    return problem;
  }
}
