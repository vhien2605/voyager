package vt.voyager.community_service.application.dto;

import java.util.UUID;

/** Thẻ của một mã được hỏi; {@code post} trống khi người hỏi không xem được hoặc bài không còn. */
public record PostCard(UUID id, PostView post) {}
