package vt.voyager.user_service.application.dto;

import java.util.List;
import java.util.UUID;

public record PutMyPreferencesCommand(
    UUID userId,
    List<String> styles,
    List<String> interests,
    Long budgetMinor,
    String budgetCurrency) {}
