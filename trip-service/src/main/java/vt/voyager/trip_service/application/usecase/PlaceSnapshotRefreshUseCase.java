package vt.voyager.trip_service.application.usecase;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import vt.voyager.trip_service.application.dto.RefreshResult;
import vt.voyager.trip_service.domain.exception.DependencyUnavailableException;
import vt.voyager.trip_service.domain.port.PlaceDirectory;
import vt.voyager.trip_service.domain.port.TransactionRunner;
import vt.voyager.trip_service.domain.repository.PlaceSnapshotRepository;
import vt.voyager.trip_service.domain.value.PlaceSnapshot;

/**
 * FR-016 (ADR-029): làm mới Place Snapshot cũ hơn 24 giờ, mỗi lần tối đa 50 Place. Place không còn
 * thì đánh dấu {@code missing}; place-service lỗi thì để nguyên cho lần sau.
 */
public class PlaceSnapshotRefreshUseCase {
  public static final int BATCH = 50;
  public static final Duration MAX_AGE = Duration.ofHours(24);

  private final PlaceDirectory places;
  private final PlaceSnapshotRepository snapshots;
  private final TransactionRunner tx;
  private final Clock clock;

  public PlaceSnapshotRefreshUseCase(
      PlaceDirectory places,
      PlaceSnapshotRepository snapshots,
      TransactionRunner tx,
      Clock clock) {
    this.places = places;
    this.snapshots = snapshots;
    this.tx = tx;
    this.clock = clock;
  }

  public RefreshResult refresh() {
    Instant now = clock.instant();
    int refreshed = 0;
    int missing = 0;
    int failed = 0;
    for (UUID placeId : snapshots.stale(now.minus(MAX_AGE), BATCH)) {
      PlaceSnapshot fresh;
      try {
        // Gọi mạng ngoài transaction; mỗi Place ghi trong transaction riêng.
        fresh = places.find(placeId).orElse(null);
      } catch (DependencyUnavailableException e) {
        failed++;
        continue;
      }
      if (fresh == null) {
        tx.inTransaction(
            () -> {
              snapshots.markMissing(placeId, now);
              return null;
            });
        missing++;
      } else {
        tx.inTransaction(
            () -> {
              snapshots.refresh(fresh, now);
              return null;
            });
        refreshed++;
      }
    }
    return new RefreshResult(refreshed, missing, failed);
  }
}
