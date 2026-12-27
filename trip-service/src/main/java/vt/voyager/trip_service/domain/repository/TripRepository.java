package vt.voyager.trip_service.domain.repository;

import java.time.Instant;
import java.time.LocalDate;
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

  /**
   * Ghi thông tin, trạng thái và điểm đến khi Revision trong DB vẫn bằng {@code trip.revision()},
   * rồi tăng Revision (RULE-17). Lệch thì {@code StaleRevisionException}.
   */
  void save(Trip trip, Instant now);

  /** Xoá Trip cùng mọi dòng con, với cùng điều kiện Revision như {@link #save}. */
  void delete(Trip trip);

  /** Có ít nhất một Activity đã xếp ngày (RULE-04). */
  boolean hasScheduledActivity(UUID tripId);

  /** ADR-037: Trip {@code CONFIRMED} có {@code today} trong khoảng ngày sang {@code IN_PROGRESS}. */
  int startTrips(LocalDate today, Instant now);

  /** ADR-037: Trip {@code CONFIRMED} hoặc {@code IN_PROGRESS} đã qua ngày cuối sang {@code COMPLETED}. */
  int completeTrips(LocalDate today, Instant now);
}
