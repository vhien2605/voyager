package vt.voyager.place_service.application.port.inbound;

import vt.voyager.place_service.domain.value.PhotoCoverage;

/** Báo cáo ảnh nội bộ (FR-009). */
public interface PhotoCoveragePort {
  PhotoCoverage coverage();
}
