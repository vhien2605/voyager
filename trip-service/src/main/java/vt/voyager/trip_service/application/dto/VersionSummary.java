package vt.voyager.trip_service.application.dto;

import vt.voyager.trip_service.domain.value.ItineraryVersion;
import vt.voyager.trip_service.domain.value.TripRole;

/**
 * Một Itinerary Version để hiển thị: vai trò hiện tại của người tạo (null nếu đã rời Trip) và
 * {@code latest} là bản có số lớn nhất.
 */
public record VersionSummary(ItineraryVersion version, TripRole createdByRole, boolean latest) {}
