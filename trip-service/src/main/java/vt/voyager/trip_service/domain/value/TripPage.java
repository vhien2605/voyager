package vt.voyager.trip_service.domain.value;

import java.util.List;

/** Một trang của danh sách Trip. */
public record TripPage(List<TripSummary> items, int page, int size, long total) {}
