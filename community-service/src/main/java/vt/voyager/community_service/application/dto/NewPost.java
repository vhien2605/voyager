package vt.voyager.community_service.application.dto;

import java.util.List;
import java.util.UUID;

/** Yêu cầu đăng như client gửi, chưa kiểm. */
public record NewPost(
    UUID clientPostId,
    String text,
    String visibility,
    UUID sharedPostId,
    List<UUID> attachmentIds,
    List<MentionInput> mentions) {}
