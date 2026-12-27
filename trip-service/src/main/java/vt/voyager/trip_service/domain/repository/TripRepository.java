package vt.voyager.trip_service.domain.repository;

import java.util.Optional;
import java.util.UUID;
import vt.voyager.trip_service.domain.aggregate.Trip;
import vt.voyager.trip_service.domain.value.TripExtras;
import vt.voyager.trip_service.domain.value.TripPage;
import vt.voyager.trip_service.domain.value.TripTab;

/** Lưu và lấy aggregate {@link Trip}. */
public interface TripRepository {
  void create(Trip trip);

  Optional<Trip> find(UUID id);

  TripPage listFor(UUID user, TripTab tab, int page, int size);

  TripExtras extras(UUID tripId);
}
