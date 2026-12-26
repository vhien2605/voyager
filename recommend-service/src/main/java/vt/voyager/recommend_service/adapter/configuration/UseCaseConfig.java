package vt.voyager.recommend_service.adapter.configuration;

import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import vt.voyager.recommend_service.application.port.inbound.MessageSearchPort;
import vt.voyager.recommend_service.application.port.inbound.MessageSyncPort;
import vt.voyager.recommend_service.application.port.outbound.IndexPort;
import vt.voyager.recommend_service.application.port.outbound.MessageMatchPort;
import vt.voyager.recommend_service.application.port.outbound.MessageSourcePort;
import vt.voyager.recommend_service.application.usecase.MessageSearchUseCase;
import vt.voyager.recommend_service.application.usecase.MessageSyncUseCase;
import vt.voyager.recommend_service.domain.repository.MessageCopyRepository;
import vt.voyager.recommend_service.domain.repository.SyncMarkRepository;

@Configuration
public class UseCaseConfig {

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  MessageSyncPort messageSyncPort(
      MessageSourcePort source,
      MessageCopyRepository copies,
      SyncMarkRepository marks,
      IndexPort index,
      Clock clock,
      @Value("${voyager.reconcile.interval}") Duration every) {
    return new MessageSyncUseCase(source, copies, marks, index, clock, every);
  }

  @Bean
  MessageSearchPort messageSearchPort(MessageMatchPort matches, SyncMarkRepository marks) {
    return new MessageSearchUseCase(matches, marks);
  }
}
