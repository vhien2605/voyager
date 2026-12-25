package vt.voyager.place_service.adapter.inbound.facade;

import java.util.function.Consumer;
import org.springframework.stereotype.Component;
import vt.voyager.place_service.application.port.inbound.IngestAdminPort;
import vt.voyager.place_service.application.port.inbound.IngestWorkerPort;
import vt.voyager.place_service.application.port.inbound.OdblExportPort;
import vt.voyager.place_service.application.port.inbound.WikidataEnrichmentPort;
import vt.voyager.place_service.domain.value.CandidatePage;
import vt.voyager.place_service.domain.value.IngestRun;
import vt.voyager.place_service.domain.value.OdblRecord;

/** Cửa vào application cho lệnh nội bộ và job nạp (C-07). */
@Component
public class IngestFacade {
  private final IngestAdminPort admin;
  private final IngestWorkerPort worker;
  private final WikidataEnrichmentPort enrichment;
  private final OdblExportPort odbl;

  public IngestFacade(
      IngestAdminPort admin,
      IngestWorkerPort worker,
      WikidataEnrichmentPort enrichment,
      OdblExportPort odbl) {
    this.admin = admin;
    this.worker = worker;
    this.enrichment = enrichment;
    this.odbl = odbl;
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

  public void exportOdbl(Consumer<OdblRecord> sink) {
    odbl.export(sink);
  }
}
