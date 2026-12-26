package vt.voyager.user_service.adapter.inbound.restful.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

public record ProfileResponse(
    UUID userId,
    String username,
    Instant usernameChangeableAt,
    String email,
    String displayName,
    String language,
    String currency,
    Map<String, Boolean> consents,
    String bio,
    String location,
    String phone,
    LocalDate birthDate,
    String visibility,
    long version,
    MyPreferencesResponse preferences,
    AvatarResponse avatar) {}
