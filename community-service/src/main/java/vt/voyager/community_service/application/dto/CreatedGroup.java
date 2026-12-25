package vt.voyager.community_service.application.dto;

import java.util.UUID;

/** {@code created} false khi yêu cầu này đã tạo nhóm từ trước. */
public record CreatedGroup(UUID id, boolean created) {}
