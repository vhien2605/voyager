package vt.voyager.user_service.application.dto;

import java.util.UUID;

public record SearchPeopleQuery(UUID viewer, String text, int page, int size) {}
