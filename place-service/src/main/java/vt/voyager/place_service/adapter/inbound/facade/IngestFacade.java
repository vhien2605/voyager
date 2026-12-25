package vt.voyager.place_service.adapter.inbound.facade;

import org.springframework.stereotype.Component;
import vt.voyager.place_service.application.port.inbound.IngestAdminPort;
import vt.voyager.place_service.application.port.inbound.IngestWorkerPort;
import vt.voyager.place_service.application.port.inbound.WikidataEnrichmentPort;
import vt.voyager.place_service.domain.value.CandidatePage;
import vt.voyager.place_service.domain.value.IngestRun;

/** Cửa vào application cho lệnh nội bộ và job nạp (C-07). */
@Component
public class IngestFacade {
  private final IngestAdminPort admin;
  private final IngestWorkerPort worker;
  private final WikidataEnrichmentPort enrichment;

  public IngestFacade(
      IngestAdminPort admin, IngestWorkerPort worker, WikidataEnrichmentPort enrichment) {
    this.admin = admin;
    this.worker = worker;
    this.enrichment = enrichment;
  }

  public IngestRun start(String province) {
    return admin.start(province);
  }

  public IngestRun findRun(String runId) {
    return admin.findRun(runId);
  }

  public CandidatePage candidates(String runId, String outcome, String page, String size) {
    return admin.candidates(runId, outcome, page, size);
  }

  public boolean runOnce() {
    return worker.runOnce();
  }

  public boolean enrichOnce() {
    return enrichment.runOnce();
  }
}
