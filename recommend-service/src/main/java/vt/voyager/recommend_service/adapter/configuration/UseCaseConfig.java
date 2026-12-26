package vt.voyager.recommend_service.adapter.configuration;

import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import vt.voyager.recommend_service.application.port.inbound.HashtagPort;
import vt.voyager.recommend_service.application.port.inbound.PersonSearchPort;
import vt.voyager.recommend_service.application.port.inbound.PersonSyncPort;
import vt.voyager.recommend_service.application.port.inbound.PostSearchPort;
import vt.voyager.recommend_service.application.port.inbound.PostSyncPort;
import vt.voyager.recommend_service.application.port.inbound.RecommendationPort;
import vt.voyager.recommend_service.application.port.outbound.HashtagIndexPort;
import vt.voyager.recommend_service.application.port.outbound.HashtagMatchPort;
import vt.voyager.recommend_service.application.port.outbound.IndexReplyPort;
import vt.voyager.recommend_service.application.port.outbound.PersonIndexPort;
import vt.voyager.recommend_service.application.port.outbound.PersonMatchPort;
import vt.voyager.recommend_service.application.port.outbound.PersonSourcePort;
import vt.voyager.recommend_service.application.port.outbound.PostIndexPort;
import vt.voyager.recommend_service.application.port.outbound.PostMatchPort;
import vt.voyager.recommend_service.application.port.outbound.PostSourcePort;
import vt.voyager.recommend_service.application.port.outbound.RankerPort;
import vt.voyager.recommend_service.application.usecase.HashtagUseCase;
import vt.voyager.recommend_service.application.usecase.PersonSearchUseCase;
import vt.voyager.recommend_service.application.usecase.PersonSyncUseCase;
import vt.voyager.recommend_service.application.usecase.PostSearchUseCase;
import vt.voyager.recommend_service.application.usecase.PostSyncUseCase;
import vt.voyager.recommend_service.application.usecase.RecommendationUseCase;
import vt.voyager.recommend_service.domain.repository.HashtagCopyRepository;
import vt.voyager.recommend_service.domain.repository.PersonCopyRepository;
import vt.voyager.recommend_service.domain.repository.PostCopyRepository;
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

  @Bean
  PostSyncPort postSyncPort(
      PostSourcePort source,
      PostCopyRepository copies,
      SyncMarkRepository marks,
      PostIndexPort index,
      IndexReplyPort replies,
      Clock clock,
      @Value("${voyager.posts.interval}") Duration every,
      @Value("${voyager.posts.outage}") Duration outage) {
    return new PostSyncUseCase(source, copies, marks, index, replies, clock, every, outage);
  }

  @Bean
  PostSearchPort postSearchPort(PostMatchPort matches, SyncMarkRepository marks) {
    return new PostSearchUseCase(matches, marks);
  }

  @Bean
  PersonSyncPort personSyncPort(
      PersonSourcePort source,
      PersonCopyRepository copies,
      SyncMarkRepository marks,
      PersonIndexPort index,
      Clock clock,
      @Value("${voyager.people.interval}") Duration every,
      @Value("${voyager.people.outage}") Duration outage) {
    return new PersonSyncUseCase(source, copies, marks, index, clock, every, outage);
  }

  @Bean
  PersonSearchPort personSearchPort(PersonMatchPort matches, SyncMarkRepository marks) {
    return new PersonSearchUseCase(matches, marks);
  }

  @Bean
  HashtagPort hashtagPort(
      PostSourcePort source,
      HashtagCopyRepository copies,
      HashtagIndexPort index,
      HashtagMatchPort matches,
      Clock clock,
      @Value("${voyager.hashtags.interval}") Duration every) {
    return new HashtagUseCase(source, copies, index, matches, clock, every);
  }

  @Bean
  RecommendationPort recommendationPort(RankerPort ranker) {
    return new RecommendationUseCase(ranker);
  }
}
