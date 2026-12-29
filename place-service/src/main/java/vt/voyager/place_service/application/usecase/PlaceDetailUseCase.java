package vt.voyager.place_service.application.usecase;

import java.util.EnumSet;
import java.util.Set;
import vt.voyager.place_service.application.dto.PhotoResult;
import vt.voyager.place_service.application.dto.PlaceDetailResult;
import vt.voyager.place_service.application.port.inbound.PlaceQueryPort;
import vt.voyager.place_service.domain.exception.PlaceNotFoundException;
import vt.voyager.place_service.domain.port.PhotoStorage;
import vt.voyager.place_service.domain.port.ProviderPhotoSource;
import vt.voyager.place_service.domain.repository.PlaceRatingRepository;
import vt.voyager.place_service.domain.repository.PlaceRepository;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.RatingSummary;

public class PlaceDetailUseCase implements PlaceQueryPort {
  private final PlaceRepository places;
  private final PhotoStorage storage;
  private final ProviderPhotoSource providerPhotos;
  private final Set<PlaceCategory> providerPhotoCategories;

  private final PlaceRatingRepository ratings;

  public PlaceDetailUseCase(
      PlaceRepository places,
      PhotoStorage storage,
      ProviderPhotoSource providerPhotos,
      PlaceRatingRepository ratings) {
    this(places, storage, providerPhotos, EnumSet.allOf(PlaceCategory.class), ratings);
  }

  public PlaceDetailUseCase(
      PlaceRepository places, PhotoStorage storage, ProviderPhotoSource providerPhotos,
      Set<PlaceCategory> providerPhotoCategories, PlaceRatingRepository ratings) {
    this.ratings = ratings;
    this.providerPhotoCategories = Set.copyOf(providerPhotoCategories);
    this.places = places;
    this.storage = storage;
    this.providerPhotos = providerPhotos;
  }

  @Override
  public PlaceDetailResult detail(PlaceId id) {
    var place = places.findById(id).orElseThrow(PlaceNotFoundException::new);
    var photos =
        place.photos().stream()
            .map(
                p ->
                    new PhotoResult(
                        storage.publicUrl(p.thumbKey()),
                        storage.publicUrl(p.displayKey()),
                        p.author(),
                        p.license(),
                        p.licenseUrl(),
                        p.sourcePageUrl(),
                        p.source()))
            .toList();
    var rating = ratings.find(id);
    return new PlaceDetailResult(
        place.id(),
        place.name(),
        place.description(),
        place.region(),
        place.address(),
        place.categories(),
        place.coordinates(),
        place.openingHours().known(),
        place.openingHours().weekView(),
        place.ticketPrice(),
        place.suggestedDurationMinutes(),
        place.dataUpdatedOn(),
        photos,
        // Chỉ báo có ảnh provider; bản thân ảnh tải riêng (ADR-006).
        place.providerPhotosEligible(providerPhotoCategories) && providerPhotos.enabled(),
        place.website(),
        place.dataSources(),
        rating.count() == 0 ? null : new RatingSummary(rating.average(), rating.count()));
  }
}
