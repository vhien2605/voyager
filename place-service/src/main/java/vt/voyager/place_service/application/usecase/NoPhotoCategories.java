package vt.voyager.place_service.application.usecase;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.place_service.domain.repository.PhotoCategoryRepository;
import vt.voyager.place_service.domain.value.CommonsCategoryName;
import vt.voyager.place_service.domain.value.PhotoCategory;
import vt.voyager.place_service.domain.value.PhotoCategorySource;
import vt.voyager.place_service.domain.value.PlaceId;

/** Kho Photo Category rỗng, cho constructor cũ không dùng category (ADR-024). */
final class NoPhotoCategories implements PhotoCategoryRepository {
  static final NoPhotoCategories INSTANCE = new NoPhotoCategories();

  private NoPhotoCategories() {}

  @Override
  public boolean enqueue(PlaceId place, PhotoCategorySource source, CommonsCategoryName name, Instant now) {
    return false;
  }

  @Override
  public Optional<PhotoCategory> claimOne(Instant now) {
    return Optional.empty();
  }

  @Override
  public void expanded(UUID id, int filesFound) {}

  @Override
  public void notFound(UUID id) {}

  @Override
  public void retry(UUID id, int attempts, Instant nextAttemptAt, String error) {}

  @Override
  public void fail(UUID id, int attempts, String error) {}
}
