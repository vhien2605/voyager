package vt.voyager.community_service.adapter.inbound.restful;

import java.net.URI;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import vt.voyager.community_service.domain.exception.DependencyUnavailableException;
import vt.voyager.community_service.domain.exception.FeedExpiredException;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.exception.NotFoundException;
import vt.voyager.community_service.domain.exception.NotPostAuthorException;
import vt.voyager.community_service.domain.exception.NothingToRetryException;
import vt.voyager.community_service.domain.exception.PostPublishingException;
import vt.voyager.community_service.domain.exception.PostLimitException;
import vt.voyager.community_service.domain.exception.PostUnavailableException;
import vt.voyager.community_service.domain.exception.ReactionLimitException;
import vt.voyager.community_service.domain.exception.SearchLimitException;
import vt.voyager.community_service.domain.exception.SearchUnavailableException;
import vt.voyager.community_service.domain.exception.SuggestLimitException;
import vt.voyager.community_service.domain.exception.UploadMissingException;
import vt.voyager.community_service.domain.exception.VersionConflictException;
import vt.voyager.community_service.domain.exception.VideoLimitException;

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

  @ExceptionHandler(NotFoundException.class)
  ProblemDetail notFound(NotFoundException e) {
    return problem(HttpStatus.NOT_FOUND, "NOT_FOUND", e.getMessage());
  }

  @ExceptionHandler(FeedExpiredException.class)
  ProblemDetail feedExpired(FeedExpiredException e) {
    return problem(HttpStatus.GONE, "FEED_EXPIRED", e.getMessage());
  }

  @ExceptionHandler(PostUnavailableException.class)
  ProblemDetail postUnavailable(PostUnavailableException e) {
    var problem = problem(HttpStatus.NOT_FOUND, "POST_UNAVAILABLE", e.getMessage());
    // Mặc định Spring ghi đường dẫn đã gọi vào instance; đặt cố định để mọi thân 404 giống hệt nhau.
    problem.setInstance(URI.create("/api/posts"));
    return problem;
  }

  @ExceptionHandler(NotPostAuthorException.class)
  ProblemDetail notPostAuthor(NotPostAuthorException e) {
    return problem(HttpStatus.FORBIDDEN, "NOT_POST_AUTHOR", e.getMessage());
  }

  @ExceptionHandler(PostLimitException.class)
  ProblemDetail postLimit(PostLimitException e) {
    var problem = problem(HttpStatus.TOO_MANY_REQUESTS, "POST_LIMIT", e.getMessage());
    problem.setProperty("retryAt", e.getRetryAt());
    return problem;
  }

  @ExceptionHandler(VersionConflictException.class)
  ProblemDetail versionConflict(VersionConflictException e) {
    return problem(HttpStatus.CONFLICT, "VERSION_CONFLICT", e.getMessage());
  }

  @ExceptionHandler(PostPublishingException.class)
  ProblemDetail postPublishing(PostPublishingException e) {
    return problem(HttpStatus.CONFLICT, "POST_PUBLISHING", e.getMessage());
  }

  @ExceptionHandler(NothingToRetryException.class)
  ProblemDetail nothingToRetry(NothingToRetryException e) {
    return problem(HttpStatus.CONFLICT, "NOTHING_TO_RETRY", e.getMessage());
  }

  @ExceptionHandler(ReactionLimitException.class)
  ProblemDetail reactionLimit(ReactionLimitException e) {
    var problem = problem(HttpStatus.TOO_MANY_REQUESTS, "REACTION_LIMIT", e.getMessage());
    problem.setProperty("retryAt", e.getRetryAt());
    return problem;
  }

  @ExceptionHandler(VideoLimitException.class)
  ProblemDetail videoLimit(VideoLimitException e) {
    var problem = problem(HttpStatus.TOO_MANY_REQUESTS, "VIDEO_LIMIT", e.getMessage());
    problem.setProperty("retryAt", e.getRetryAt());
    return problem;
  }

  @ExceptionHandler(UploadMissingException.class)
  ProblemDetail uploadMissing(UploadMissingException e) {
    var problem = problem(HttpStatus.CONFLICT, "UPLOAD_MISSING", e.getMessage());
    problem.setProperty("attachmentIds", e.getAttachmentIds());
    return problem;
  }

  /** Chờ khoá quá 2 giây hoặc đụng ràng buộc unique: gửi lại là an toàn. */
  @ExceptionHandler({ConcurrencyFailureException.class, DuplicateKeyException.class})
  ProblemDetail conflict(RuntimeException e) {
    return problem(HttpStatus.CONFLICT, "CONFLICT", "Đang có thao tác khác, hãy thử lại");
  }

  @ExceptionHandler(DependencyUnavailableException.class)
  ProblemDetail dependencyDown(DependencyUnavailableException e) {
    return problem(HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE", e.getMessage());
  }

  @ExceptionHandler(SearchLimitException.class)
  ProblemDetail searchLimit(SearchLimitException e) {
    var problem = problem(HttpStatus.TOO_MANY_REQUESTS, "SEARCH_LIMIT", e.getMessage());
    problem.setProperty("retryAt", e.getRetryAt());
    return problem;
  }

  @ExceptionHandler(SuggestLimitException.class)
  ProblemDetail suggestLimit(SuggestLimitException e) {
    var problem = problem(HttpStatus.TOO_MANY_REQUESTS, "SUGGEST_LIMIT", e.getMessage());
    problem.setProperty("retryAt", e.getRetryAt());
    return problem;
  }

  @ExceptionHandler(SearchUnavailableException.class)
  ProblemDetail searchDown(SearchUnavailableException e) {
    return problem(HttpStatus.SERVICE_UNAVAILABLE, "SEARCH_UNAVAILABLE", e.getMessage());
  }

  @ExceptionHandler({DataAccessResourceFailureException.class, TransactionException.class})
  ProblemDetail databaseDown(RuntimeException e) {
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
