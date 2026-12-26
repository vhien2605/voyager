package vt.voyager.community_service.application.dto;

import java.util.UUID;

/** Một lượt đang chờ: bài và Index version của lệnh đã gửi. */
public record PublishingTurn(UUID postId, long version) {}
