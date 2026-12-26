package vt.voyager.place_service.adapter.configuration;

import java.time.Clock;
import java.time.Duration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.place_service.adapter.outbound.client.DisabledProviderPhotoSource;
import vt.voyager.place_service.adapter.outbound.client.GooglePlacesPhotoAdapter;
import vt.voyager.place_service.adapter.outbound.persistence.repository.JdbcProviderPhotoQuota;
import vt.voyager.place_service.application.port.inbound.ProviderPhotoPort;
import vt.voyager.place_service.application.usecase.ProviderPhotosUseCase;
import vt.voyager.place_service.domain.port.ProviderPhotoQuota;
import vt.voyager.place_service.domain.port.ProviderPhotoSource;
import vt.voyager.place_service.domain.repository.PlaceRepository;

/** Ảnh Google (ADR-006). */
@Configuration
@EnableConfigurationProperties(GoogleProperties.class)
public class ProviderPhotoConfig {

  @Bean
  ProviderPhotoSource providerPhotoSource(GoogleProperties google) {
    if (google.apiKey() == null || google.apiKey().isBlank()) {
      return new DisabledProviderPhotoSource();
    }
    return new GooglePlacesPhotoAdapter(google.baseUrl(), google.apiKey(), Duration.ofSeconds(2));
  }

  @Bean
  ProviderPhotoQuota providerPhotoQuota(
      JdbcClient jdbc, TransactionTemplate tx, GoogleProperties google) {
    return new JdbcProviderPhotoQuota(jdbc, tx, google.monthlyCallLimit());
  }

  @Bean
  ProviderPhotoPort providerPhotoPort(
      PlaceRepository places,
      ProviderPhotoSource source,
      ProviderPhotoQuota quota,
      Clock clock,
      GoogleProperties google) {
    return new ProviderPhotosUseCase(
        places,
        source,
        quota,
        clock,
        System.getLogger(ProviderPhotosUseCase.class.getName()),
        Duration.ofSeconds(2),
        google.photoCategories());
  }
}
