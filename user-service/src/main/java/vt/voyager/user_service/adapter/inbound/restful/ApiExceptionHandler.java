package vt.voyager.user_service.adapter.inbound.restful;

import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import vt.voyager.user_service.domain.exception.AdminAccessRequiredException;
import vt.voyager.user_service.domain.exception.DirectoryUnavailableException;
import vt.voyager.user_service.domain.exception.EmailAlreadyUsedException;
import vt.voyager.user_service.domain.exception.FriendRequestGoneException;
import vt.voyager.user_service.domain.exception.FriendRequestLimitException;
import vt.voyager.user_service.domain.exception.IdentityProviderUnavailableException;
import vt.voyager.user_service.domain.exception.InvalidFieldException;
import vt.voyager.user_service.domain.exception.NotFollowableException;
import vt.voyager.user_service.domain.exception.ProfileNotFoundException;
import vt.voyager.user_service.domain.exception.RevocationUnavailableException;
import vt.voyager.user_service.domain.exception.RoleHierarchyViolationException;
import vt.voyager.user_service.domain.exception.SearchLimitException;
import vt.voyager.user_service.domain.exception.SearchUnavailableException;
import vt.voyager.user_service.domain.exception.StorageUnavailableException;
import vt.voyager.user_service.domain.exception.TicketNotFoundException;
import vt.voyager.user_service.domain.exception.UploadMissingException;
import vt.voyager.user_service.domain.exception.UserNotFoundException;
import vt.voyager.user_service.domain.exception.UsernameCooldownException;
import vt.voyager.user_service.domain.exception.UsernameTakenException;
import vt.voyager.user_service.domain.exception.VersionConflictException;

@RestControllerAdvice
public class ApiExceptionHandler {

  @ExceptionHandler(EmailAlreadyUsedException.class)
  ProblemDetail emailAlreadyUsed(EmailAlreadyUsedException e) {
    var problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    problem.setProperty("code", "EMAIL_ALREADY_USED");
    return problem;
  }

  @ExceptionHandler(FriendRequestGoneException.class)
  ProblemDetail friendRequestGone(FriendRequestGoneException e) {
    return problem(HttpStatus.NOT_FOUND, "REQUEST_GONE", e.getMessage());
  }

  @ExceptionHandler(FriendRequestLimitException.class)
  ProblemDetail friendRequestLimit(FriendRequestLimitException e) {
    var problem = problem(HttpStatus.TOO_MANY_REQUESTS, "FRIEND_REQUEST_LIMIT", e.getMessage());
    problem.setProperty("retryAt", e.getRetryAt());
    return problem;
  }

  @ExceptionHandler(SearchLimitException.class)
  ProblemDetail searchLimit(SearchLimitException e) {
    var problem = problem(HttpStatus.TOO_MANY_REQUESTS, "SEARCH_LIMIT", e.getMessage());
    problem.setProperty("retryAt", e.getRetryAt());
    return problem;
  }

  @ExceptionHandler(SearchUnavailableException.class)
  ProblemDetail searchUnavailable(SearchUnavailableException e) {
    return problem(HttpStatus.SERVICE_UNAVAILABLE, "SEARCH_UNAVAILABLE", e.getMessage());
  }

  @ExceptionHandler(NotFollowableException.class)
  ProblemDetail notFollowable(NotFollowableException e) {
    return problem(HttpStatus.FORBIDDEN, "NOT_FOLLOWABLE", e.getMessage());
  }

  @ExceptionHandler(UserNotFoundException.class)
  ProblemDetail userNotFound(UserNotFoundException e) {
    return problem(HttpStatus.NOT_FOUND, "NOT_FOUND", e.getMessage());
  }

  /** Phiên bản client gửi đã cũ, hoặc có giao dịch khác vừa ghi xong trước. */
  @ExceptionHandler({VersionConflictException.class, OptimisticLockingFailureException.class})
  ProblemDetail versionConflict(RuntimeException e) {
    return problem(
        HttpStatus.CONFLICT, "VERSION_CONFLICT", new VersionConflictException().getMessage());
  }

  /** Chờ khoá quá lâu, deadlock hoặc hai giao dịch cùng tạo một dòng: gọi lại là được. */
  @ExceptionHandler({ConcurrencyFailureException.class, DuplicateKeyException.class})
  ProblemDetail conflict(RuntimeException e) {
    return problem(HttpStatus.CONFLICT, "CONFLICT", "Có thao tác khác cùng lúc, hãy thử lại");
  }

  @ExceptionHandler(UsernameTakenException.class)
  ProblemDetail usernameTaken(UsernameTakenException e) {
    return problem(HttpStatus.CONFLICT, "USERNAME_TAKEN", e.getMessage());
  }

  @ExceptionHandler(UsernameCooldownException.class)
  ProblemDetail usernameCooldown(UsernameCooldownException e) {
    var problem = problem(HttpStatus.CONFLICT, "USERNAME_COOLDOWN", e.getMessage());
    problem.setProperty("availableAt", e.getAvailableAt());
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

  @ExceptionHandler(TicketNotFoundException.class)
  ProblemDetail ticketNotFound(TicketNotFoundException e) {
    return problem(HttpStatus.NOT_FOUND, "NOT_FOUND", e.getMessage());
  }

  @ExceptionHandler(UploadMissingException.class)
  ProblemDetail uploadMissing(UploadMissingException e) {
    return problem(HttpStatus.CONFLICT, "UPLOAD_MISSING", e.getMessage());
  }

  @ExceptionHandler(StorageUnavailableException.class)
  ProblemDetail storageUnavailable(StorageUnavailableException e) {
    return problem(HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE", e.getMessage());
  }

  @ExceptionHandler(DirectoryUnavailableException.class)
  ProblemDetail directoryUnavailable(DirectoryUnavailableException e) {
    return problem(HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE", e.getMessage());
  }

  @ExceptionHandler(RoleHierarchyViolationException.class)
  ProblemDetail hierarchy(RoleHierarchyViolationException e) {
    return problem(HttpStatus.FORBIDDEN, "ROLE_HIERARCHY_VIOLATION", e.getMessage());
  }

  @ExceptionHandler(AdminAccessRequiredException.class)
  ProblemDetail adminRequired(AdminAccessRequiredException e) {
    return problem(HttpStatus.FORBIDDEN, "FORBIDDEN", e.getMessage());
  }

  @ExceptionHandler(IdentityProviderUnavailableException.class)
  ProblemDetail identityProviderUnavailable(IdentityProviderUnavailableException e) {
    return problem(HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE", e.getMessage());
  }

  private static ProblemDetail problem(HttpStatus status, String code, String detail) {
    var problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setProperty("code", code);
    return problem;
  }

  private static ProblemDetail validationFailed(String detail) {
    var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
    problem.setProperty("code", "VALIDATION_FAILED");
    return problem;
  }
}
