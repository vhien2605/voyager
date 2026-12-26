package vt.voyager.user_service.adapter.configuration;

import java.security.SecureRandom;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import vt.voyager.user_service.application.port.inbound.SearchHistoryPort;
import vt.voyager.user_service.application.usecase.SearchHistoryUseCase;
import vt.voyager.user_service.domain.port.SearchQuotaPort;
import vt.voyager.user_service.domain.repository.SearchHistoryRepository;
import vt.voyager.user_service.application.port.inbound.ActivityPort;
import vt.voyager.user_service.application.port.inbound.AdministrationPort;
import vt.voyager.user_service.application.port.inbound.AiProfileQueryPort;
import vt.voyager.user_service.application.port.inbound.AvatarPort;
import vt.voyager.user_service.application.port.inbound.CredentialChangePort;
import vt.voyager.user_service.application.port.inbound.EmailSyncPort;
import vt.voyager.user_service.application.port.inbound.InternalSocialPort;
import vt.voyager.user_service.application.port.outbound.CircleQueryPort;
import vt.voyager.user_service.application.port.outbound.PeopleIndexPort;
import vt.voyager.user_service.application.port.inbound.ProfileCommandPort;
import vt.voyager.user_service.application.port.inbound.ProfileQueryPort;
import vt.voyager.user_service.application.port.inbound.PublicProfilePort;
import vt.voyager.user_service.application.port.inbound.SessionPort;
import vt.voyager.user_service.application.port.inbound.SocialGraphPort;
import vt.voyager.user_service.application.port.outbound.AccountDirectoryPort;
import vt.voyager.user_service.application.port.outbound.ActivityQueryPort;
import vt.voyager.user_service.application.port.outbound.PublicProfileQueryPort;
import vt.voyager.user_service.application.usecase.ActivityUseCase;
import vt.voyager.user_service.application.usecase.AdministrationUseCase;
import vt.voyager.user_service.application.usecase.AiProfileQueryUseCase;
import vt.voyager.user_service.application.usecase.AvatarUseCase;
import vt.voyager.user_service.application.usecase.CredentialChangeUseCase;
import vt.voyager.user_service.application.usecase.EmailSyncUseCase;
import vt.voyager.user_service.application.usecase.ProfileAssembler;
import vt.voyager.user_service.application.usecase.InternalSocialUseCase;
import vt.voyager.user_service.application.usecase.ProfileCommandUseCase;
import vt.voyager.user_service.application.usecase.ProfileQueryUseCase;
import vt.voyager.user_service.application.usecase.PublicProfileUseCase;
import vt.voyager.user_service.application.usecase.SessionUseCase;
import vt.voyager.user_service.application.usecase.SocialGraphUseCase;
import vt.voyager.user_service.domain.port.AccountAdminPort;
import vt.voyager.user_service.domain.port.EventPublisherPort;
import vt.voyager.user_service.domain.port.IdentityProviderPort;
import vt.voyager.user_service.domain.port.ObjectStoragePort;
import vt.voyager.user_service.domain.port.PairLockPort;
import vt.voyager.user_service.domain.port.TokenRevocationPort;
import vt.voyager.user_service.domain.repository.ActivityRepository;
import vt.voyager.user_service.domain.repository.AuditRepository;
import vt.voyager.user_service.domain.repository.AvatarRepository;
import vt.voyager.user_service.domain.repository.InboxRepository;
import vt.voyager.user_service.domain.repository.PreferenceRepository;
import vt.voyager.user_service.domain.repository.ProfileRepository;
import vt.voyager.user_service.domain.repository.SocialGraphRepository;
import vt.voyager.user_service.domain.repository.UploadTicketRepository;
import vt.voyager.user_service.domain.repository.UsernameRepository;

@Configuration
@EnableScheduling
@EnableConfigurationProperties({KeycloakProperties.class, StorageProperties.class})
public class UseCaseConfig {
  @Bean
  ProfileAssembler profileAssembler(
      PreferenceRepository preferences,
      AvatarRepository avatars,
      UsernameRepository usernames,
      Clock clock,
      EventPublisherPort events) {
    return new ProfileAssembler(
        preferences, avatars, usernames, new SecureRandom(), clock, events);
  }

  @Bean
  ProfileQueryPort profileQueryPort(ProfileRepository profiles, ProfileAssembler assembler) {
    return new ProfileQueryUseCase(profiles, assembler);
  }

  @Bean
  EmailSyncPort emailSyncPort(ProfileRepository profiles, IdentityProviderPort identityProvider) {
    return new EmailSyncUseCase(profiles, identityProvider);
  }

  @Bean
  ProfileCommandPort profileCommandPort(
      ProfileRepository profiles,
      PreferenceRepository preferences,
      UsernameRepository usernames,
      SocialGraphRepository graph,
      ProfileAssembler assembler,
      ActivityRepository activities,
      Clock clock,
      EventPublisherPort events) {
    return new ProfileCommandUseCase(
        profiles, preferences, usernames, graph, assembler, activities, clock, events);
  }

  @Bean
  PublicProfilePort publicProfilePort(
      PublicProfileQueryPort people,
      PreferenceRepository preferences,
      SearchQuotaPort quota,
      Clock clock,
      CircleQueryPort circles,
      PeopleIndexPort index) {
    return new PublicProfileUseCase(people, preferences, quota, clock, circles, index);
  }

  @Bean
  SearchHistoryPort searchHistoryPort(
      SearchHistoryRepository histories, PublicProfileQueryPort people, Clock clock) {
    return new SearchHistoryUseCase(histories, people, clock);
  }

  @Bean
  SocialGraphPort socialGraphPort(
      PairLockPort pairs,
      SocialGraphRepository graph,
      PublicProfileQueryPort people,
      EventPublisherPort events,
      Clock clock) {
    return new SocialGraphUseCase(pairs, graph, people, events, clock);
  }

  @Bean
  AiProfileQueryPort aiProfileQueryPort(
      ProfileRepository profiles,
      PreferenceRepository preferences,
      ActivityQueryPort activities) {
    return new AiProfileQueryUseCase(profiles, preferences, activities);
  }

  @Bean
  AvatarPort avatarPort(
      ProfileRepository profiles,
      AvatarRepository avatars,
      UploadTicketRepository tickets,
      ObjectStoragePort storage,
      EventPublisherPort events,
      InboxRepository inbox,
      ActivityRepository activities,
      Clock clock) {
    return new AvatarUseCase(
        profiles, avatars, tickets, storage, events, inbox, activities, clock);
  }

  @Bean
  ActivityPort activityPort(
      ActivityRepository activities,
      ActivityQueryPort history,
      IdentityProviderPort identityProvider,
      Clock clock) {
    return new ActivityUseCase(activities, history, identityProvider, clock);
  }

  @Bean
  AdministrationPort administrationPort(
      AccountAdminPort identity,
      AccountDirectoryPort accounts,
      AuditRepository audits,
      ActivityRepository activities,
      TokenRevocationPort revocations,
      Clock clock,
      EventPublisherPort events) {
    return new AdministrationUseCase(
        identity, accounts, audits, activities, revocations, clock, events);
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

  @Bean
  InternalSocialPort internalSocialPort(
      PublicProfileQueryPort people,
      SocialGraphRepository graph,
      CircleQueryPort circles,
      ProfileRepository profiles,
      PreferenceRepository preferences,
      AccountDirectoryPort accounts,
      Clock clock) {
    return new InternalSocialUseCase(
        people, graph, circles, profiles, preferences, accounts, clock);
  }
}
