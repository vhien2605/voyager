package vt.voyager.place_service.adapter.inbound.scheduler;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vt.voyager.place_service.adapter.inbound.facade.IngestFacade;

/**
 * Chạy Wikidata Enrichment trên {@code ingestTaskScheduler} (ADR-016). Use case tự giữ khoảng cách
 * 2 giây giữa hai lô; tắt bằng {@code voyager.ingest.enabled=false} hoặc {@code
 * voyager.wikidata.enabled=false}.
 */
@Component
@ConditionalOnProperty(
    name = {"voyager.ingest.enabled", "voyager.wikidata.enabled"},
    havingValue = "true",
    matchIfMissing = true)
public class WikidataEnrichmentScheduler {
  private final IngestFacade facade;

  public WikidataEnrichmentScheduler(IngestFacade facade) {
    this.facade = facade;
  }

  @Scheduled(
      initialDelayString = "${voyager.wikidata.poll-interval:5s}",
      fixedDelayString = "${voyager.wikidata.poll-interval:5s}",
      scheduler = "ingestTaskScheduler")
  public void run() {
    facade.enrichOnce();
  }
}
