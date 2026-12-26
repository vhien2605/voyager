package vt.voyager.messaging_service.adapter.configuration;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import vt.voyager.messaging_service.application.port.inbound.AttachmentPort;
import vt.voyager.messaging_service.application.port.inbound.ConversationPort;
import vt.voyager.messaging_service.application.port.inbound.GroupPort;
import vt.voyager.messaging_service.application.port.inbound.MessageFeedPort;
import vt.voyager.messaging_service.application.port.inbound.MessagePort;
import vt.voyager.messaging_service.application.port.inbound.SearchPort;
import vt.voyager.messaging_service.application.port.inbound.SessionPort;
import vt.voyager.messaging_service.application.port.inbound.SocialEventPort;
import vt.voyager.messaging_service.application.port.outbound.AttachmentQueryPort;
import vt.voyager.messaging_service.application.port.outbound.ConversationQueryPort;
import vt.voyager.messaging_service.application.port.outbound.MessageFeedQueryPort;
import vt.voyager.messaging_service.application.port.outbound.MessageIndexPort;
import vt.voyager.messaging_service.application.port.outbound.MessageQueryPort;
import vt.voyager.messaging_service.application.port.outbound.SearchQueryPort;
import vt.voyager.messaging_service.application.usecase.AttachmentUseCase;
import vt.voyager.messaging_service.application.usecase.ConversationUseCase;
import vt.voyager.messaging_service.application.usecase.GroupUseCase;
import vt.voyager.messaging_service.application.usecase.MessageFeedUseCase;
import vt.voyager.messaging_service.application.usecase.MessageUseCase;
import vt.voyager.messaging_service.application.usecase.SearchUseCase;
import vt.voyager.messaging_service.application.usecase.SessionUseCase;
import vt.voyager.messaging_service.application.usecase.SocialEventUseCase;
import vt.voyager.messaging_service.domain.port.ActionQuotaPort;
import vt.voyager.messaging_service.domain.port.EventPublisherPort;
import vt.voyager.messaging_service.domain.port.MessageablePort;
import vt.voyager.messaging_service.domain.port.ObjectStoragePort;
import vt.voyager.messaging_service.domain.port.ReceiptSignalPort;
import vt.voyager.messaging_service.domain.port.SharedPostPort;
import vt.voyager.messaging_service.domain.port.TokenRevocationPort;
import vt.voyager.messaging_service.domain.port.UserDirectoryPort;
import vt.voyager.messaging_service.domain.repository.AttachmentRepository;
import vt.voyager.messaging_service.domain.repository.ConversationRepository;
import vt.voyager.messaging_service.domain.repository.MessageRepository;
import vt.voyager.messaging_service.domain.repository.VideoQuotaRepository;

@Configuration
public class UseCaseConfig {

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  ConversationPort conversationPort(
      ConversationRepository conversations,
      ConversationQueryPort conversationQuery,
      MessageablePort messageable,
      UserDirectoryPort directory,
      EventPublisherPort events,
      ReceiptSignalPort receipts,
      Clock clock) {
    return new ConversationUseCase(
        conversations, conversationQuery, messageable, directory, events, receipts, clock);
  }

  @Bean
  MessagePort messagePort(
      ConversationRepository conversations,
      ConversationQueryPort conversationQuery,
      MessageRepository messages,
      MessageQueryPort messageQuery,
      MessageablePort messageable,
      UserDirectoryPort directory,
      ActionQuotaPort quota,
      EventPublisherPort events,
      ReceiptSignalPort receipts,
      AttachmentRepository attachments,
      ObjectStoragePort storage,
      VideoQuotaRepository videos,
      SharedPostPort shares,
      Clock clock) {
    return new MessageUseCase(
        conversations,
        conversationQuery,
        messages,
        messageQuery,
        messageable,
        directory,
        quota,
        events,
        receipts,
        attachments,
        storage,
        videos,
        shares,
        clock);
  }

  @Bean
  GroupPort groupPort(
      ConversationRepository conversations,
      MessageRepository messages,
      AttachmentRepository attachments,
      MessageablePort messageable,
      EventPublisherPort events,
      Clock clock) {
    return new GroupUseCase(conversations, messages, attachments, messageable, events, clock);
  }

  @Bean
  AttachmentPort attachmentPort(
      ConversationRepository conversations,
      AttachmentRepository attachments,
      AttachmentQueryPort attachmentQuery,
      ObjectStoragePort storage,
      MessageablePort messageable,
      EventPublisherPort events,
      VideoQuotaRepository videos,
      Clock clock) {
    return new AttachmentUseCase(
        conversations,
        attachments,
        attachmentQuery,
        storage,
        messageable,
        events,
        videos,
        clock);
  }

  @Bean
  SearchPort searchPort(
      ConversationRepository conversations,
      ConversationQueryPort conversationQuery,
      SearchQueryPort search,
      MessageIndexPort index,
      UserDirectoryPort directory) {
    return new SearchUseCase(conversations, conversationQuery, search, index, directory);
  }

  @Bean
  SessionPort sessionPort(TokenRevocationPort revocations) {
    return new SessionUseCase(revocations);
  }

  @Bean
  SocialEventPort socialEventPort(MessageablePort messageable) {
    return new SocialEventUseCase(messageable);
  }

  @Bean
  MessageFeedPort messageFeedPort(MessageFeedQueryPort feed) {
    return new MessageFeedUseCase(feed);
  }
}
