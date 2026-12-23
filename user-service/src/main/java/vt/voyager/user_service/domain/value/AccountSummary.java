package vt.voyager.user_service.domain.value;

public record AccountSummary(
    UserId userId, String email, String displayName, RoleLevel roleLevel, boolean locked) {}
