package vt.voyager.user_service.application.dto;

import java.util.Set;
import java.util.UUID;

public record ChangeAccountRoleCommand(
    UUID actorId, Set<String> actorRoles, UUID targetId, String role, boolean grant) {}
