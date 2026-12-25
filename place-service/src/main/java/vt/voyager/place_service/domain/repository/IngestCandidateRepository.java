package vt.voyager.place_service.domain.repository;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import vt.voyager.place_service.domain.value.CandidateOutcome;
import vt.voyager.place_service.domain.value.CandidatePage;
import vt.voyager.place_service.domain.value.CandidatePair;
import vt.voyager.place_service.domain.value.IngestCandidate;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.StoredCandidate;

/** Ingest Candidate của từng run (FR-006, FR-008). */
public interface IngestCandidateRepository {
  void deleteAll(UUID runId);

  void insertBatch(UUID runId, List<IngestCandidate> candidates);

  /** Các cặp candidate cùng run, cùng tên đã fold. */
  List<CandidatePair> sameNamePairs(UUID runId);

  /** Candidate chưa có outcome, theo {@code osm_ref}. */
  List<StoredCandidate> nextUnprocessed(UUID runId, int limit);

  void markOutcome(
      UUID runId,
      String osmRef,
      CandidateOutcome outcome,
      String reason,
      PlaceId placeId,
      List<PlaceId> matches,
      String error);

  Map<CandidateOutcome, Long> countOutcomes(UUID runId);

  CandidatePage findByOutcome(UUID runId, CandidateOutcome outcome, int page, int size);
}
