package vt.voyager.place_service.adapter.inbound.scheduler;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vt.voyager.place_service.adapter.inbound.facade.IngestFacade;

/**
 * Nhận Ingest Run theo lịch trên {@code ingestTaskScheduler} (ADR-010, NFR-002). Tắt bằng {@code
 * voyager.ingest.enabled=false}.
 */
@Component
@ConditionalOnProperty(name = "voyager.ingest.enabled", havingValue = "true", matchIfMissing = true)
public class IngestScheduler {
  private final IngestFacade facade;

  public IngestScheduler(IngestFacade facade) {
    this.facade = facade;
  }

  @Scheduled(
      initialDelayString = "${voyager.ingest.poll-interval:15s}",
      fixedDelayString = "${voyager.ingest.poll-interval:15s}",
      scheduler = "ingestTaskScheduler")
  public void run() {
    facade.runOnce();
  }
}
