package vt.voyager.user_service.domain.value;

import java.util.List;

public record ActivityPage(List<Activity> items, long total) {}
