package vt.voyager.community_service.adapter.inbound.restful.dto.request;

import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

/** Tên và danh sách người do domain kiểm, để lỗi mang đúng field. */
public record CreateGroupRequest(
    @NotNull UUID clientRequestId, String name, List<UUID> memberIds) {}
