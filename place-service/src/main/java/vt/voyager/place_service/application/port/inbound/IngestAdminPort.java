package vt.voyager.place_service.application.port.inbound;

import vt.voyager.place_service.domain.value.CandidatePage;
import vt.voyager.place_service.domain.value.IngestRun;

/** Lệnh nội bộ cho Ingest Run (FR-004, FR-012). Tham số là chuỗi thô từ request. */
public interface IngestAdminPort {
  IngestRun start(String province);

  IngestRun findRun(String runId);

  CandidatePage candidates(String runId, String outcome, String page, String size);
}
