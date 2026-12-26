package vt.voyager.place_service.adapter.inbound.facade;

import java.util.function.Consumer;
import org.springframework.stereotype.Component;
import vt.voyager.place_service.application.port.inbound.CommonsPhotoPort;
import vt.voyager.place_service.application.port.inbound.GoogleLinkPort;
import vt.voyager.place_service.application.port.inbound.IngestAdminPort;
import vt.voyager.place_service.application.port.inbound.IngestWorkerPort;
import vt.voyager.place_service.application.port.inbound.OdblExportPort;
import vt.voyager.place_service.application.port.inbound.PhotoCoveragePort;
import vt.voyager.place_service.application.port.inbound.WikidataEnrichmentPort;
import vt.voyager.place_service.domain.value.CandidatePage;
import vt.voyager.place_service.domain.value.IngestRun;
import vt.voyager.place_service.domain.value.OdblRecord;
import vt.voyager.place_service.domain.value.PhotoCoverage;

/** Cửa vào application cho lệnh nội bộ và job nạp (C-07). */
@Component
public class IngestFacade {
  private final IngestAdminPort admin;
  private final IngestWorkerPort worker;
  private final WikidataEnrichmentPort enrichment;
  private final OdblExportPort odbl;
  private final CommonsPhotoPort photos;
  private final PhotoCoveragePort coverage;
  private final GoogleLinkPort googleLinks;

  public IngestFacade(
      IngestAdminPort admin,
      IngestWorkerPort worker,
      WikidataEnrichmentPort enrichment,
      OdblExportPort odbl,
      CommonsPhotoPort photos,
      PhotoCoveragePort coverage,
      GoogleLinkPort googleLinks) {
    this.admin = admin;
    this.worker = worker;
    this.enrichment = enrichment;
    this.odbl = odbl;
    this.photos = photos;
    this.coverage = coverage;
    this.googleLinks = googleLinks;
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

  public boolean resolvePhotosOnce() {
    return photos.runOnce();
  }

  public boolean linkGoogleOnce() {
    return googleLinks.runOnce();
  }

  public PhotoCoverage photoCoverage() {
    return coverage.coverage();
  }

  public void exportOdbl(Consumer<OdblRecord> sink) {
    odbl.export(sink);
  }
}
