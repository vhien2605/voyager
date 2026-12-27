package vt.voyager.trip_service.adapter.inbound.scheduler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vt.voyager.trip_service.adapter.inbound.facade.TripFacade;

/**
 * ADR-037: chạy khi khởi động rồi mỗi 10 phút. Tắt lịch bằng {@code voyager.lifecycle.enabled=false};
 * test gọi {@link #run()} trực tiếp với Clock cố định.
 */
@Component
public class TripLifecycleJob {
  private static final Logger log = LoggerFactory.getLogger(TripLifecycleJob.class);

  private final TripFacade trips;
  private final boolean enabled;

  public TripLifecycleJob(
      TripFacade trips, @Value("${voyager.lifecycle.enabled:true}") boolean enabled) {
    this.trips = trips;
    this.enabled = enabled;
  }

  @Scheduled(
      initialDelayString = "${voyager.lifecycle.initial-delay:PT0S}",
      fixedDelayString = "${voyager.lifecycle.interval:PT10M}")
  public void scheduled() {
    if (enabled) {
      run();
    }
  }

  public void run() {
    int changed = trips.advanceLifecycle();
    if (changed > 0) {
      log.info("Đổi trạng thái {} Trip theo ngày", changed);
    }
  }
}
