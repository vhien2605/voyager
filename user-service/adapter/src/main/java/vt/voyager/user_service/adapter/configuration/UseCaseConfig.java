package vt.voyager.user_service.adapter.configuration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import vt.voyager.user_service.application.port.inbound.ProfileQueryPort;
import vt.voyager.user_service.application.port.inbound.SessionPort;
import vt.voyager.user_service.application.usecase.ProfileQueryUseCase;
import vt.voyager.user_service.application.usecase.SessionUseCase;
import vt.voyager.user_service.domain.port.TokenRevocationPort;
import vt.voyager.user_service.domain.repository.ProfileRepository;

@Configuration
public class UseCaseConfig {
  @Bean
  ProfileQueryPort profileQueryPort(ProfileRepository profiles) {
    return new ProfileQueryUseCase(profiles);
  }

  @Bean
  SessionPort sessionPort(TokenRevocationPort revocations) {
    return new SessionUseCase(revocations);
  }
}
