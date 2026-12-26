package vt.voyager.place_service.domain.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import vt.voyager.place_service.domain.value.CommonsFileName;
import vt.voyager.place_service.domain.value.ExistingPhoto;
import vt.voyager.place_service.domain.value.NewPhoto;
import vt.voyager.place_service.domain.value.PhotoCandidate;
import vt.voyager.place_service.domain.value.PhotoCandidateSource;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.RejectReason;

/** Hàng đợi {@code photo_candidates} (ADR-019). */
public interface PhotoCandidateRepository {
  /** {@code false} khi cặp (Place, file) đã có hoặc Place không tồn tại. */
  boolean enqueue(PlaceId place, PhotoCandidateSource source, CommonsFileName file, Integer positionHint, Instant now);

  /**
   * Tạo Photo Candidate {@code CURATED} cho mỗi Curated Photo đã có Place mang ref {@code OSM}
   * tương ứng (FR-007); trả số dòng mới.
   */
  int enqueueCurated(Instant now);

  /** Ứng viên {@code PENDING} đến hạn, theo nguồn (CURATED trước) rồi cũ trước. */
  List<PhotoCandidate> claimBatch(int limit, Instant now);

  /** Mọi dòng {@code place_photos} của Place, kể cả {@code REMOVED}. */
  List<ExistingPhoto> existingPhotos(PlaceId place);

  /** Chèn {@code place_photos} PENDING và đặt ứng viên {@code RESOLVED}. */
  void resolve(UUID candidate, PlaceId place, UUID photoId, NewPhoto photo);

  void reject(UUID candidate, RejectReason reason);

  void retry(UUID candidate, int attempts, Instant nextAttemptAt, String error);

  void fail(UUID candidate, int attempts, String error);
}
