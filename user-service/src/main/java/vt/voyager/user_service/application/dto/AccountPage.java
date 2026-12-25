package vt.voyager.user_service.application.dto;

import java.util.List;

public record AccountPage(List<AccountSummary> items, long total) {}
