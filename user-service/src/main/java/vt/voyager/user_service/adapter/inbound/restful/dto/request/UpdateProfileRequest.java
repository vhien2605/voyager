package vt.voyager.user_service.adapter.inbound.restful.dto.request;

import java.time.LocalDate;

public record UpdateProfileRequest(
    String displayName,
    String bio,
    String location,
    String phone,
    LocalDate birthDate,
    String language,
    String currency,
    Long version) {}
