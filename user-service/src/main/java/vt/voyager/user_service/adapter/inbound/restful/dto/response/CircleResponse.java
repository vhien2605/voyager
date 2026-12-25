package vt.voyager.user_service.adapter.inbound.restful.dto.response;

import java.util.List;
import java.util.UUID;

public record CircleResponse(List<UUID> friendIds, List<UUID> followingIds, List<UUID> blockedIds) {}
