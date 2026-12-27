package vt.voyager.trip_service.domain.value;

import java.time.LocalTime;

/** Giờ bắt đầu và kết thúc trong cùng một ngày; kết thúc sau bắt đầu (RULE-10). */
public record TimeSlot(LocalTime start, LocalTime end) {}
