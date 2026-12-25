package vt.voyager.user_service.application.dto;

import vt.voyager.user_service.domain.value.RoleLevel;
import vt.voyager.user_service.domain.value.UserId;

public record AccountSummary(
    UserId userId, String email, String displayName, RoleLevel roleLevel, boolean locked) {}
