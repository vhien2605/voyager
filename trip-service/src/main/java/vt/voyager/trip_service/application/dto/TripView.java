package vt.voyager.trip_service.application.dto;

import vt.voyager.trip_service.domain.aggregate.Trip;
import vt.voyager.trip_service.domain.value.TripExtras;
import vt.voyager.trip_service.domain.value.TripRole;

/** Một Trip như người xem thấy: vai trò của họ và các số tính từ lịch trình. */
public record TripView(Trip trip, TripRole viewerRole, TripExtras extras) {}
