package vt.voyager.user_service.application.dto;

import java.util.Map;
import java.util.UUID;

public record ProfileResult(
    UUID userId,
    String email,
    String displayName,
    String language,
    String currency,
    Map<String, Boolean> consents) {}
