package vt.voyager.place_service.adapter.configuration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import vt.voyager.place_service.application.port.inbound.PlaceQueryPort;
import vt.voyager.place_service.application.port.inbound.SearchPlacesPort;
import vt.voyager.place_service.application.usecase.PlaceDetailUseCase;
import vt.voyager.place_service.application.usecase.SearchPlacesUseCase;
import vt.voyager.place_service.domain.repository.PlaceRepository;

/** Use case là Java thuần; bean được tạo ở đây để application không phụ thuộc Spring. */
@Configuration
public class UseCaseConfig {

  @Bean
  PlaceQueryPort placeQueryPort(PlaceRepository places) {
    return new PlaceDetailUseCase(places);
  }

  @Bean
  SearchPlacesPort searchPlacesPort(PlaceRepository places) {
    return new SearchPlacesUseCase(places);
  }
}
