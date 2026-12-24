package vt.voyager.user_service.domain.value;

import java.util.List;

public record AccountPage(List<AccountSummary> items, long total) {}
