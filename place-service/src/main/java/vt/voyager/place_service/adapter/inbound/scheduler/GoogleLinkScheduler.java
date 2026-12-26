package vt.voyager.place_service.adapter.inbound.scheduler;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vt.voyager.place_service.adapter.inbound.facade.IngestFacade;

/**
 * Chạy Google Link trên {@code ingestTaskScheduler} (ADR-022, ADR-023). Không có key thì use case
 * không gửi gì; tắt hẳn bằng {@code voyager.ingest.enabled=false}.
 */
@Component
@ConditionalOnProperty(name = "voyager.ingest.enabled", havingValue = "true", matchIfMissing = true)
public class GoogleLinkScheduler {
  private final IngestFacade facade;

  public GoogleLinkScheduler(IngestFacade facade) {
    this.facade = facade;
  }

  @Scheduled(
      initialDelayString = "${voyager.google.link.poll-interval:5s}",
      fixedDelayString = "${voyager.google.link.poll-interval:5s}",
      scheduler = "ingestTaskScheduler")
  public void run() {
    facade.linkGoogleOnce();
  }
}
