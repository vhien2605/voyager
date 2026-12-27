package vt.voyager.trip_service.adapter.configuration;

import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;
import vt.voyager.trip_service.adapter.outbound.client.HttpRegionDirectory;
import vt.voyager.trip_service.application.usecase.TripLifecycleUseCase;
import vt.voyager.trip_service.application.usecase.TripUseCase;
import vt.voyager.trip_service.domain.port.RegionDirectory;
import vt.voyager.trip_service.domain.port.TransactionRunner;
import vt.voyager.trip_service.domain.repository.TripRepository;

/** Dựng use case bằng tay: tầng application không phụ thuộc Spring (C-07). */
@Configuration
public class UseCaseConfig {

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  RegionDirectory regionDirectory(
      @Qualifier("placeService") RestClient http,
      @Value("${voyager.place-service.base-url}") String baseUrl,
      @Value("${voyager.place-service.regions-ttl}") Duration ttl,
      Clock clock) {
    return new HttpRegionDirectory(http, baseUrl, ttl, clock);
  }

  @Bean
  TripUseCase tripUseCase(
      TripRepository trips, RegionDirectory regions, TransactionRunner tx, Clock clock) {
    return new TripUseCase(trips, regions, tx, clock);
  }

  @Bean
  TripLifecycleUseCase tripLifecycleUseCase(
      TripRepository trips, TransactionRunner tx, Clock clock) {
    return new TripLifecycleUseCase(trips, tx, clock);
  }
}
