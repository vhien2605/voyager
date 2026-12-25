package vt.voyager.community_service.domain.value;

import java.util.UUID;

/** Cái để tìm một cuộc trò chuyện theo tên: tên nhóm, hoặc người kia ({@code peer}). */
public record ConversationTitle(UUID id, String name, UserId peer) {}
