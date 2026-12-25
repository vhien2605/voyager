package vt.voyager.community_service.adapter.inbound.restful.dto.response;

import java.util.List;
import java.util.UUID;

/** {@code userIds} chỉ có vài người đầu; {@code count} là tổng số. */
public record SystemResponse(
    String action, List<UUID> userIds, int count, String name, UUID newAdminId) {}
