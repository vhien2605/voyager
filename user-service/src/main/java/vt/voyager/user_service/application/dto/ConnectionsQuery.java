package vt.voyager.user_service.application.dto;

import java.util.UUID;
import vt.voyager.user_service.domain.value.Connection;

public record ConnectionsQuery(UUID viewer, UUID owner, Connection kind, int page, int size) {}
