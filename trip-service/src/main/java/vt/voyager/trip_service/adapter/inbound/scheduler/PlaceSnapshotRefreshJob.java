package vt.voyager.trip_service.adapter.inbound.scheduler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vt.voyager.trip_service.adapter.inbound.facade.PlaceRefreshFacade;

/**
 * FR-016: làm mới Place Snapshot mỗi 30 phút. Tắt lịch bằng {@code
 * voyager.place-refresh.enabled=false}; test gọi {@link #run()} trực tiếp.
 */
@Component
public class PlaceSnapshotRefreshJob {
  private static final Logger log = LoggerFactory.getLogger(PlaceSnapshotRefreshJob.class);

  private final PlaceRefreshFacade places;
  private final boolean enabled;

  public PlaceSnapshotRefreshJob(
      PlaceRefreshFacade places, @Value("${voyager.place-refresh.enabled:true}") boolean enabled) {
    this.places = places;
    this.enabled = enabled;
  }

  @Scheduled(
      initialDelayString = "${voyager.place-refresh.initial-delay:PT1M}",
      fixedDelayString = "${voyager.place-refresh.interval:PT30M}")
  public void scheduled() {
    if (enabled) {
      run();
    }
  }

  public void run() {
    var result = places.refresh();
    if (result.any()) {
      log.info(
          "Làm mới Place Snapshot: {} cập nhật, {} không còn, {} lỗi",
          result.refreshed(),
          result.missing(),
          result.failed());
    }
  }
}
