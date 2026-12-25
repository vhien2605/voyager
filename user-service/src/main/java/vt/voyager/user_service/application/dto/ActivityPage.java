package vt.voyager.user_service.application.dto;

import java.util.List;
import vt.voyager.user_service.domain.value.Activity;

public record ActivityPage(List<Activity> items, long total) {}
