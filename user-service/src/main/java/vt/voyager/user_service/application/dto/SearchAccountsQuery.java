package vt.voyager.user_service.application.dto;

import java.util.Set;
import java.util.UUID;

public record SearchAccountsQuery(UUID actorId, Set<String> actorRoles, String text, int page, int size) {}
