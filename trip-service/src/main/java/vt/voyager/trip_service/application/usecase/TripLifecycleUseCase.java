package vt.voyager.trip_service.application.usecase;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import vt.voyager.trip_service.domain.port.TransactionRunner;
import vt.voyager.trip_service.domain.repository.TripRepository;

/**
 * ADR-037: Trip đã xác nhận tự sang {@code IN_PROGRESS} vào ngày đầu và {@code COMPLETED} sau ngày
 * cuối, theo ngày ở Việt Nam. Hai lệnh có điều kiện nên chạy lặp hay song song đều an toàn.
 */
public class TripLifecycleUseCase {
  public static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");

  private final TripRepository trips;
  private final TransactionRunner tx;
  private final Clock clock;

  public TripLifecycleUseCase(TripRepository trips, TransactionRunner tx, Clock clock) {
    this.trips = trips;
    this.tx = tx;
    this.clock = clock;
  }

  /** Số Trip đã đổi trạng thái. */
  public int advance() {
    var now = clock.instant();
    LocalDate today = LocalDate.ofInstant(now, VIETNAM);
    return tx.inTransaction(() -> trips.startTrips(today, now) + trips.completeTrips(today, now));
  }
}
