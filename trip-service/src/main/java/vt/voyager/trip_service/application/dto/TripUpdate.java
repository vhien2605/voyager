package vt.voyager.trip_service.application.dto;

/** Kết quả sửa Trip: Trip mới và số Activity đã dời vào Unscheduled khi rút ngắn (FR-004). */
public record TripUpdate(TripView view, int movedToUnscheduled) {}
