package vt.voyager.messaging_service.application.dto;

import java.util.UUID;
import vt.voyager.messaging_service.domain.value.UserId;

/** Cái để tìm một cuộc trò chuyện theo tên: tên nhóm, hoặc người kia ({@code peer}). */
public record ConversationTitle(UUID id, String name, UserId peer) {}
