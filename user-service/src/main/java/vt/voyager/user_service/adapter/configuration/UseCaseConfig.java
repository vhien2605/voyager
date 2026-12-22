package vt.voyager.user_service.adapter.configuration;

import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import vt.voyager.user_service.application.port.inbound.AiProfileQueryPort;
import vt.voyager.user_service.application.port.inbound.CredentialChangePort;
import vt.voyager.user_service.application.port.inbound.ProfileCommandPort;
import vt.voyager.user_service.application.port.inbound.ProfileQueryPort;
import vt.voyager.user_service.application.port.inbound.SessionPort;
import vt.voyager.user_service.application.usecase.AiProfileQueryUseCase;
import vt.voyager.user_service.application.usecase.CredentialChangeUseCase;
import vt.voyager.user_service.application.usecase.ProfileCommandUseCase;
import vt.voyager.user_service.application.usecase.ProfileQueryUseCase;
import vt.voyager.user_service.application.usecase.SessionUseCase;
import vt.voyager.user_service.domain.port.IdentityProviderPort;
import vt.voyager.user_service.domain.port.TokenRevocationPort;
import vt.voyager.user_service.domain.repository.ActivityRepository;
import vt.voyager.user_service.domain.repository.PreferenceRepository;
import vt.voyager.user_service.domain.repository.ProfileRepository;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(KeycloakProperties.class)
public class UseCaseConfig {
  @Bean
  ProfileQueryPort profileQueryPort(
      ProfileRepository profiles, PreferenceRepository preferences) {
    return new ProfileQueryUseCase(profiles, preferences);
  }

  @Bean
  ProfileCommandPort profileCommandPort(
      ProfileRepository profiles,
      PreferenceRepository preferences,
      ActivityRepository activities,
      Clock clock) {
    return new ProfileCommandUseCase(profiles, preferences, activities, clock);
  }

  @Bean
  AiProfileQueryPort aiProfileQueryPort(
      ProfileRepository profiles,
      PreferenceRepository preferences,
      ActivityRepository activities) {
    return new AiProfileQueryUseCase(profiles, preferences, activities);
  }

  @Bean
  SessionPort sessionPort(TokenRevocationPort revocations) {
    return new SessionUseCase(revocations);
  }

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  CredentialChangePort credentialChangePort(
      IdentityProviderPort identityProvider, TokenRevocationPort revocations, Clock clock) {
    return new CredentialChangeUseCase(identityProvider, revocations, clock);
  }
}
