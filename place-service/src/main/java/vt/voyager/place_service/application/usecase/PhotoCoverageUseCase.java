package vt.voyager.place_service.application.usecase;

import java.util.EnumMap;
import java.util.Map;
import vt.voyager.place_service.application.port.inbound.PhotoCoveragePort;
import vt.voyager.place_service.domain.repository.PhotoCoverageRepository;
import vt.voyager.place_service.domain.value.GoogleLinkStatus;
import vt.voyager.place_service.domain.value.PhotoCandidateSource;
import vt.voyager.place_service.domain.value.PhotoCandidateStatus;
import vt.voyager.place_service.domain.value.PhotoCategoryStatus;
import vt.voyager.place_service.domain.value.PhotoCoverage;
import vt.voyager.place_service.domain.value.RejectReason;

/** Gom số đếm của Photo Candidate, Photo Category, Curated chưa gắn và Google Link (FR-009). */
public class PhotoCoverageUseCase implements PhotoCoveragePort {
  private final PhotoCoverageRepository repository;
  private final boolean googleEnabled;

  public PhotoCoverageUseCase(PhotoCoverageRepository repository, boolean googleEnabled) {
    this.repository = repository;
    this.googleEnabled = googleEnabled;
  }

  @Override
  public PhotoCoverage coverage() {
    Map<PhotoCandidateSource, Map<PhotoCandidateStatus, Long>> raw = repository.candidateCounts();
    Map<PhotoCandidateSource, Map<PhotoCandidateStatus, Long>> candidates = new EnumMap<>(PhotoCandidateSource.class);
    for (PhotoCandidateSource source : PhotoCandidateSource.values()) {
      candidates.put(
          source, PhotoCoverage.complete(PhotoCandidateStatus.class, raw.getOrDefault(source, Map.of())));
    }
    return new PhotoCoverage(
        candidates,
        PhotoCoverage.complete(PhotoCategoryStatus.class, repository.categoryCounts()),
        PhotoCoverage.complete(RejectReason.class, repository.rejectedCounts()),
        repository.curatedUnlinked(),
        googleEnabled,
        PhotoCoverage.complete(GoogleLinkStatus.class, repository.googleLinkCounts()));
  }
}
