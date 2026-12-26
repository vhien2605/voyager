package vt.voyager.community_service.application.dto;

import java.util.UUID;

/** Người ứng với {@code @[number]} trong chữ. */
public record MentionInput(int number, UUID userId) {}
