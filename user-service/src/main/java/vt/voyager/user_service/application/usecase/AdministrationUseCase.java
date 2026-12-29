package vt.voyager.user_service.application.usecase;

import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.user_service.application.dto.AccountPageResult;
import vt.voyager.user_service.application.dto.AccountResult;
import vt.voyager.user_service.application.dto.ChangeAccountRoleCommand;
import vt.voyager.user_service.application.dto.ChangeAccountStatusCommand;
import vt.voyager.user_service.application.dto.SearchAccountsQuery;
import vt.voyager.user_service.application.port.inbound.AdministrationPort;
import vt.voyager.user_service.domain.aggregate.AuditEntry;
import vt.voyager.user_service.domain.event.UserLockChanged;
import vt.voyager.user_service.domain.event.UserSearchChanged;
import vt.voyager.user_service.domain.port.EventPublisherPort;
import vt.voyager.user_service.domain.criteria.AccountCriteria;
import vt.voyager.user_service.domain.exception.AdminAccessRequiredException;
import vt.voyager.user_service.domain.exception.IdentityProviderUnavailableException;
import vt.voyager.user_service.domain.exception.InvalidFieldException;
import vt.voyager.user_service.domain.exception.ProfileNotFoundException;
import vt.voyager.user_service.domain.exception.RevocationUnavailableException;
import vt.voyager.user_service.domain.exception.RoleHierarchyViolationException;
import vt.voyager.user_service.domain.port.AccountAdminPort;
import vt.voyager.user_service.domain.port.TokenRevocationPort;
import vt.voyager.user_service.application.port.outbound.AccountDirectoryPort;
import vt.voyager.user_service.domain.repository.ActivityRepository;
import vt.voyager.user_service.domain.repository.AuditRepository;
import vt.voyager.user_service.domain.value.AccountEvent;
import vt.voyager.user_service.domain.value.ActivityType;
import vt.voyager.user_service.domain.value.AuditAction;
import vt.voyager.user_service.domain.value.AuditResult;
import vt.voyager.user_service.domain.value.PlainText;
import vt.voyager.user_service.domain.value.RoleLevel;
import vt.voyager.user_service.domain.value.UserId;

@RequiredArgsConstructor
public class AdministrationUseCase implements AdministrationPort {
  private static final int MAX_SIZE = 100;

  private final AccountAdminPort identity;
  private final AccountDirectoryPort accounts;
  private final AuditRepository audits;
  private final ActivityRepository activities;
  private final TokenRevocationPort revocations;
  private final Clock clock;
  private final EventPublisherPort events;

  @Override
  public AccountPageResult search(SearchAccountsQuery query) {
    UserId actor = new UserId(query.actorId());
    RoleLevel level = RoleLevel.highestOf(query.actorRoles());
    if (!level.isAdministrator()) {
      audit(actor, null, AuditAction.SEARCH, null, AuditResult.DENIED);
      throw new AdminAccessRequiredException();
    }
    if (query.page() < 0) {
      throw new InvalidFieldException("page");
    }
    if (query.size() < 1 || query.size() > MAX_SIZE) {
      throw new InvalidFieldException("size");
    }
    if (query.text() != null && PlainText.hasNul(query.text())) {
      throw new InvalidFieldException("q");
    }
    var found =
        accounts.search(
            new AccountCriteria(
                query.text() == null ? "" : query.text().strip(),
                level.visibleLevels(),
                query.page(),
                query.size()));
    audit(actor, null, AuditAction.SEARCH, null, AuditResult.SUCCESS);
    return new AccountPageResult(
        found.items().stream().map(AccountResult::from).toList(),
        query.page(),
        query.size(),
        found.total());
  }

  @Override
  public AccountResult changeStatus(ChangeAccountStatusCommand command) {
    if (command.locked() == null) {
      throw new InvalidFieldException("locked");
    }
    boolean locked = command.locked();
    return change(
        new Attempt(
            new UserId(command.actorId()),
            RoleLevel.highestOf(command.actorRoles()),
            new UserId(command.targetId()),
            locked ? AuditAction.LOCK : AuditAction.UNLOCK,
            null),
        () -> identity.setLocked(new UserId(command.targetId()), locked),
        () ->
            accounts.recordLocked(
                new UserId(command.targetId()),
                locked,
                changed -> {
                  events.publish(new UserSearchChanged(command.targetId()));
                  if (changed) {
                    events.publish(new UserLockChanged(command.targetId()));
                  }
                }),
        locked ? ActivityType.ACCOUNT_LOCKED : ActivityType.ACCOUNT_UNLOCKED,
        locked,
        locked);
  }

  @Override
  public AccountResult changeRole(ChangeAccountRoleCommand command) {
    RoleLevel role = assignable(command.role());
    UserId target = new UserId(command.targetId());
    return change(
        new Attempt(
            new UserId(command.actorId()),
            RoleLevel.highestOf(command.actorRoles()),
            target,
            command.grant() ? AuditAction.GRANT_ROLE : AuditAction.REVOKE_ROLE,
            role),
        () -> {
          if (command.grant()) {
            identity.grantRole(target, role);
          } else {
            identity.revokeRole(target, role);
          }
        },
        () -> identity.roleLevel(target).ifPresent(it -> accounts.recordRoleLevel(target, it)),
        command.grant() ? ActivityType.ROLE_GRANTED : ActivityType.ROLE_REVOKED,
        true,
        null);
  }

  @Override
  public void recordRoleLevel(UUID userId, java.util.Set<String> roles) {
    accounts.recordRoleLevel(new UserId(userId), RoleLevel.highestOf(roles));
  }

  private record Attempt(
      UserId actor, RoleLevel level, UserId target, AuditAction action, RoleLevel role) {}

  private AccountResult change(
      Attempt attempt,
      Runnable apply,
      Runnable record,
      ActivityType activity,
      boolean revokeTokens,
      Boolean locked) {
    try {
      // Kiểm những gì biết được từ token trước, để người không đủ quyền không gọi tới Keycloak.
      if (!attempt.level().isAdministrator()
          || attempt.actor().equals(attempt.target())
          || (attempt.role() != null && !attempt.level().canAssign(attempt.role()))) {
        throw new RoleHierarchyViolationException();
      }
      RoleLevel target =
          identity.roleLevel(attempt.target()).orElseThrow(ProfileNotFoundException::new);
      if (!attempt.level().canManage(target)) {
        throw new RoleHierarchyViolationException();
      }
      apply.run();
      // Chặn token cũ trước khi ghi danh bạ: database lỗi thì token vẫn đã bị chặn (EC-005).
      if (revokeTokens) {
        revocations.revokeUser(attempt.target(), clock.instant());
      }
      record.run();
    } catch (RoleHierarchyViolationException e) {
      audit(attempt, AuditResult.DENIED);
      throw e;
    } catch (RuntimeException e) {
      auditFailure(attempt, e);
      throw e;
    }
    audit(attempt, AuditResult.SUCCESS);
    activities.appendOnce(
        new AccountEvent(
            "admin:" + UUID.randomUUID(), attempt.target(), activity, clock.instant()));
    // Tài khoản chưa từng đăng nhập vào app không có trong danh bạ (ADR-002), thao tác vẫn đã xong.
    return accounts
        .findById(attempt.target())
        .map(AccountResult::from)
        .orElseGet(
            () ->
                AccountResult.outsideDirectory(
                    attempt.target().value(),
                    identity.roleLevel(attempt.target()).map(Enum::name).orElse(null),
                    locked));
  }

  /** Ghi được thì ghi; lỗi khi ghi audit không được che mất lỗi gốc. */
  private void auditFailure(Attempt attempt, RuntimeException cause) {
    try {
      audit(attempt, AuditResult.FAILED);
    } catch (RuntimeException e) {
      cause.addSuppressed(e);
    }
  }

  private static RoleLevel assignable(String role) {
    for (RoleLevel level : RoleLevel.values()) {
      // USER là role gốc của mọi tài khoản, không cấp hay thu hồi.
      if (level != RoleLevel.USER && level.name().equals(role)) {
        return level;
      }
    }
    throw new InvalidFieldException("role");
  }

  private void audit(Attempt attempt, AuditResult result) {
    audit(
        attempt.actor(),
        attempt.target(),
        attempt.action(),
        attempt.role() == null ? null : attempt.role().name(),
        result);
  }

  private void audit(
      UserId actor, UserId target, AuditAction action, String role, AuditResult result) {
    audits.append(
        new AuditEntry(
            UUID.randomUUID(), actor, target, action, role, result, clock.instant()));
  }
}
