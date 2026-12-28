package vt.voyager.notification_service.adapter.configuration;

import java.time.Clock;
import vt.voyager.notification_service.application.port.inbound.PostEventPort;
import vt.voyager.notification_service.application.port.inbound.PresencePort;
import vt.voyager.notification_service.application.usecase.PostEventUseCase;
import vt.voyager.notification_service.application.usecase.PresenceUseCase;
import vt.voyager.notification_service.domain.port.FriendsPort;
import vt.voyager.notification_service.domain.repository.PresenceSettingRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import vt.voyager.notification_service.application.port.inbound.BellPort;
import vt.voyager.notification_service.application.port.inbound.RealtimePort;
import vt.voyager.notification_service.application.port.inbound.ReviewEventPort;
import vt.voyager.notification_service.application.port.inbound.SessionPort;
import vt.voyager.notification_service.application.port.inbound.SocialEventPort;
import vt.voyager.notification_service.application.usecase.BellUseCase;
import vt.voyager.notification_service.application.usecase.RealtimeUseCase;
import vt.voyager.notification_service.application.usecase.ReviewEventUseCase;
import vt.voyager.notification_service.application.usecase.SessionUseCase;
import vt.voyager.notification_service.application.usecase.SocialEventUseCase;
import vt.voyager.notification_service.domain.port.PushPort;
import vt.voyager.notification_service.domain.port.TicketPort;
import vt.voyager.notification_service.domain.port.TokenRevocationPort;
import vt.voyager.notification_service.domain.port.UserDirectoryPort;
import vt.voyager.notification_service.domain.repository.ActorMarkRepository;
import vt.voyager.notification_service.domain.repository.InboxRepository;
import vt.voyager.notification_service.domain.repository.NotificationRepository;
import vt.voyager.notification_service.domain.repository.SocialHistoryRepository;

@Configuration
@EnableScheduling
public class UseCaseConfig {

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  SocialEventPort socialEventPort(
      InboxRepository inbox,
      NotificationRepository notifications,
      SocialHistoryRepository history,
      Clock clock) {
    return new SocialEventUseCase(inbox, notifications, history, clock);
  }

  @Bean
  BellPort bellPort(
      NotificationRepository notifications,
      SocialHistoryRepository history,
      ActorMarkRepository marks,
      UserDirectoryPort directory,
      Clock clock) {
    return new BellUseCase(notifications, history, marks, directory, clock);
  }

  @Bean
  PostEventPort postEventPort(
      InboxRepository inbox,
      NotificationRepository notifications,
      SocialHistoryRepository history,
      ActorMarkRepository marks,
      Clock clock) {
    return new PostEventUseCase(inbox, notifications, history, marks, clock);
  }

  @Bean
  ReviewEventPort reviewEventPort(InboxRepository inbox, NotificationRepository notifications) {
    return new ReviewEventUseCase(inbox, notifications);
  }

  @Bean
  RealtimePort realtimePort(
      TicketPort tickets, TokenRevocationPort revocations, PushPort push, Clock clock) {
    return new RealtimeUseCase(tickets, revocations, push, clock);
  }

  /** Mỗi việc đẩy trạng thái một virtual thread, để luồng nhận event không phải chờ. */
  @Bean
  PresencePort presencePort(
      FriendsPort friends, PresenceSettingRepository settings, PushPort push, Clock clock) {
    return new PresenceUseCase(friends, settings, push, clock, Thread::startVirtualThread);
  }

  @Bean
  SessionPort sessionPort(TokenRevocationPort revocations) {
    return new SessionUseCase(revocations);
  }
}
