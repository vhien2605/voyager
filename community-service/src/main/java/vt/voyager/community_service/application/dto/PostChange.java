package vt.voyager.community_service.application.dto;

import java.util.List;
import java.util.UUID;

/** Yêu cầu sửa như client gửi, chưa kiểm; {@code version} là bản client đã đọc. */
public record PostChange(
    Long version,
    String text,
    String visibility,
    List<UUID> attachmentIds,
    List<MentionInput> mentions) {}
