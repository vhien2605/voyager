package vt.voyager.user_service.adapter.inbound.restful.dto;

import java.util.Map;
import java.util.UUID;

public record ProfileResponse(
    UUID userId,
    String email,
    String displayName,
    String language,
    String currency,
    Map<String, Boolean> consents) {}
