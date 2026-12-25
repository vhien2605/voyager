package vt.voyager.community_service.adapter.inbound.restful;

import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import vt.voyager.community_service.domain.exception.CommentLimitException;
import vt.voyager.community_service.domain.exception.CommentUnavailableException;
import vt.voyager.community_service.domain.exception.CommentVersionConflictException;
import vt.voyager.community_service.domain.exception.CommentsClosedException;
import vt.voyager.community_service.domain.exception.NotCommentAuthorException;
import vt.voyager.community_service.domain.exception.NotPostAuthorException;

/** Lỗi của bình luận; phần chung ở {@link ApiExceptionHandler}. */
@RestControllerAdvice
public class CommentExceptionHandler {

  @ExceptionHandler(CommentUnavailableException.class)
  ProblemDetail unavailable(CommentUnavailableException e) {
    var problem = problem(HttpStatus.NOT_FOUND, "COMMENT_UNAVAILABLE", e);
    // Như POST_UNAVAILABLE: instance cố định để mọi thân 404 giống hệt nhau.
    problem.setInstance(URI.create("/api/comments"));
    return problem;
  }

  @ExceptionHandler(CommentsClosedException.class)
  ProblemDetail closed(CommentsClosedException e) {
    return problem(HttpStatus.FORBIDDEN, "COMMENTS_CLOSED", e);
  }

  @ExceptionHandler(NotCommentAuthorException.class)
  ProblemDetail notCommentAuthor(NotCommentAuthorException e) {
    return problem(HttpStatus.FORBIDDEN, "NOT_COMMENT_AUTHOR", e);
  }

  @ExceptionHandler(NotPostAuthorException.class)
  ProblemDetail notPostAuthor(NotPostAuthorException e) {
    return problem(HttpStatus.FORBIDDEN, "NOT_POST_AUTHOR", e);
  }

  @ExceptionHandler(CommentVersionConflictException.class)
  ProblemDetail versionConflict(CommentVersionConflictException e) {
    return problem(HttpStatus.CONFLICT, "VERSION_CONFLICT", e);
  }

  @ExceptionHandler(CommentLimitException.class)
  ProblemDetail limit(CommentLimitException e) {
    var problem = problem(HttpStatus.TOO_MANY_REQUESTS, "COMMENT_LIMIT", e);
    problem.setProperty("retryAt", e.getRetryAt());
    return problem;
  }

  private static ProblemDetail problem(HttpStatus status, String code, RuntimeException e) {
    var problem = ProblemDetail.forStatusAndDetail(status, e.getMessage());
    problem.setProperty("code", code);
    return problem;
  }
}
