package vt.voyager.user_service.application.dto;

import java.time.Instant;
import java.util.UUID;

public record SearchEntryResult(UUID id, String text, Instant searchedAt) {}
