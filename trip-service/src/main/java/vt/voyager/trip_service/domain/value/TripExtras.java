package vt.voyager.trip_service.domain.value;

/** Số Activity và ảnh bìa của một Trip, tính từ lịch trình khi đọc. */
public record TripExtras(int activityCount, Photo cover) {}
