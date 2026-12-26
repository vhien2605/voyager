package vt.voyager.place_service.domain.repository;

import java.util.List;
import java.util.Map;
import vt.voyager.place_service.domain.value.CuratedUnlinked;
import vt.voyager.place_service.domain.value.GoogleLinkStatus;
import vt.voyager.place_service.domain.value.PhotoCandidateSource;
import vt.voyager.place_service.domain.value.PhotoCandidateStatus;
import vt.voyager.place_service.domain.value.PhotoCategoryStatus;
import vt.voyager.place_service.domain.value.RejectReason;

/** Số đếm chỉ đọc cho báo cáo ảnh nội bộ (FR-009). Khoá vắng mặt nghĩa là 0. */
public interface PhotoCoverageRepository {
  Map<PhotoCandidateSource, Map<PhotoCandidateStatus, Long>> candidateCounts();

  Map<RejectReason, Long> rejectedCounts();

  Map<PhotoCategoryStatus, Long> categoryCounts();

  Map<GoogleLinkStatus, Long> googleLinkCounts();

  List<CuratedUnlinked> curatedUnlinked();
}
