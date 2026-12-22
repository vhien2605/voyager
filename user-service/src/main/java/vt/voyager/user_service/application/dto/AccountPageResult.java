package vt.voyager.user_service.application.dto;

import java.util.List;

public record AccountPageResult(List<AccountResult> items, int page, int size, long total) {}
