package vt.voyager.user_service.application.dto;

import java.time.LocalDate;
import java.util.UUID;

public record UpdateMyProfileCommand(
    UUID userId,
    String displayName,
    String bio,
    String location,
    String phone,
    LocalDate birthDate,
    String language,
    String currency,
    Long version) {}
