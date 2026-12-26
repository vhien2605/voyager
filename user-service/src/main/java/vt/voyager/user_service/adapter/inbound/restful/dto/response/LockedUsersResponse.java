package vt.voyager.user_service.adapter.inbound.restful.dto.response;

import java.util.List;
import java.util.UUID;

public record LockedUsersResponse(List<UUID> ids) {}
