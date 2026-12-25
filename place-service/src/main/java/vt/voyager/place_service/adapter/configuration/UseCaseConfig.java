package vt.voyager.place_service.adapter.configuration;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import vt.voyager.place_service.application.port.inbound.PlaceFiltersPort;
import vt.voyager.place_service.application.port.inbound.PlaceQueryPort;
import vt.voyager.place_service.application.port.inbound.SearchPlacesPort;
import vt.voyager.place_service.application.usecase.PlaceDetailUseCase;
import vt.voyager.place_service.application.usecase.PlaceFiltersUseCase;
import vt.voyager.place_service.application.usecase.SearchPlacesUseCase;
import vt.voyager.place_service.domain.repository.PlaceRepository;

/** Use case là Java thuần; bean được tạo ở đây để application không phụ thuộc Spring. */
@Configuration
public class UseCaseConfig {

  /** Seam thời gian của "đang mở" (03-design.md, Testability seams). */
  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  PlaceQueryPort placeQueryPort(PlaceRepository places) {
    return new PlaceDetailUseCase(places);
  }

  @Bean
  SearchPlacesPort searchPlacesPort(PlaceRepository places, Clock clock) {
    return new SearchPlacesUseCase(places, clock);
  }

  @Bean
  PlaceFiltersPort placeFiltersPort() {
    return new PlaceFiltersUseCase();
  }
}
