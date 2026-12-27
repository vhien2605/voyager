package vt.voyager.place_service.adapter.configuration;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import vt.voyager.place_service.application.port.inbound.PhotoImportPort;
import vt.voyager.place_service.application.port.inbound.PlaceFiltersPort;
import vt.voyager.place_service.application.port.inbound.RegionsPort;
import vt.voyager.place_service.application.port.inbound.PlaceQueryPort;
import vt.voyager.place_service.application.port.inbound.SearchPlacesPort;
import vt.voyager.place_service.application.usecase.PhotoImportUseCase;
import vt.voyager.place_service.application.usecase.PlaceDetailUseCase;
import vt.voyager.place_service.application.usecase.PlaceFiltersUseCase;
import vt.voyager.place_service.application.usecase.RegionsUseCase;
import vt.voyager.place_service.application.usecase.SearchPlacesUseCase;
import vt.voyager.place_service.domain.port.PhotoSourceFetcher;
import vt.voyager.place_service.domain.port.PhotoStorage;
import vt.voyager.place_service.domain.port.ProviderPhotoSource;
import vt.voyager.place_service.domain.repository.PlacePhotoRepository;
import vt.voyager.place_service.domain.repository.PlaceRepository;
import vt.voyager.place_service.domain.repository.RegionRepository;

/** Use case là Java thuần; bean được tạo ở đây để application không phụ thuộc Spring. */
@Configuration
public class UseCaseConfig {

  /** Seam thời gian của "đang mở" (03-design.md, Testability seams). */
  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  PlaceQueryPort placeQueryPort(
      PlaceRepository places,
      PhotoStorage storage,
      ProviderPhotoSource providerPhotos,
      GoogleProperties google) {
    return new PlaceDetailUseCase(places, storage, providerPhotos, google.photoCategories());
  }

  @Bean
  SearchPlacesPort searchPlacesPort(
      PlaceRepository places, Clock clock, PhotoStorage storage, RegionRepository regions) {
    return new SearchPlacesUseCase(places, clock, storage, regions);
  }

  @Bean
  PhotoImportPort photoImportPort(
      PlacePhotoRepository photos, PhotoSourceFetcher fetcher, PhotoStorage storage) {
    return new PhotoImportUseCase(photos, fetcher, storage);
  }

  @Bean
  PlaceFiltersPort placeFiltersPort(RegionRepository regions) {
    return new PlaceFiltersUseCase(regions);
  }

  @Bean
  RegionsPort regionsPort(RegionRepository regions) {
    return new RegionsUseCase(regions);
  }
}
