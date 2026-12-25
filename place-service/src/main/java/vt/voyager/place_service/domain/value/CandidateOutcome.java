package vt.voyager.place_service.domain.value;

/** Kết quả xử lý một Ingest Candidate; mỗi candidate có đúng một kết quả. */
public enum CandidateOutcome {
  CREATED,
  MERGED,
  AMBIGUOUS,
  SKIPPED,
  FAILED
}
