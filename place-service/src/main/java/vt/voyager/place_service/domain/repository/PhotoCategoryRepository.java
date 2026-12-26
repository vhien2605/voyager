package vt.voyager.place_service.domain.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.place_service.domain.value.CommonsCategoryName;
import vt.voyager.place_service.domain.value.PhotoCategory;
import vt.voyager.place_service.domain.value.PhotoCategorySource;
import vt.voyager.place_service.domain.value.PlaceId;

/** Hàng đợi {@code photo_categories} (ADR-024). */
public interface PhotoCategoryRepository {
  /** {@code false} khi cặp (Place, category) đã có hoặc Place không tồn tại. */
  boolean enqueue(PlaceId place, PhotoCategorySource source, CommonsCategoryName name, Instant now);

  /** Photo Category {@code PENDING} đến hạn, cũ nhất trước. */
  Optional<PhotoCategory> claimOne(Instant now);

  void expanded(UUID id, int filesFound);

  void notFound(UUID id);

  void retry(UUID id, int attempts, Instant nextAttemptAt, String error);

  void fail(UUID id, int attempts, String error);
}
