package vt.voyager.community_service.adapter.configuration;

import vt.voyager.community_service.domain.repository.ContentRemovalRepository;
import vt.voyager.community_service.application.usecase.ModerationUseCase;
import vt.voyager.community_service.application.port.inbound.ModerationPort;
import vt.voyager.community_service.application.port.inbound.HashtagPort;
import vt.voyager.community_service.application.port.outbound.PostQueryPort;
import vt.voyager.community_service.application.usecase.HashtagUseCase;
import vt.voyager.community_service.application.usecase.MentionUseCase;
import vt.voyager.community_service.application.usecase.PostTagsUseCase;
import java.time.Clock;
import vt.voyager.community_service.application.usecase.PostListUseCase;
import vt.voyager.community_service.application.port.inbound.FeedPort;
import vt.voyager.community_service.application.usecase.FeedUseCase;
import vt.voyager.community_service.application.port.outbound.FeedQueryPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import vt.voyager.community_service.application.usecase.PostWriteUseCase;
import vt.voyager.community_service.application.usecase.PostRemovalUseCase;
import vt.voyager.community_service.application.port.inbound.PostWritePort;
import vt.voyager.community_service.domain.repository.PostQuotaRepository;
import vt.voyager.community_service.domain.repository.PostRepository;
import vt.voyager.community_service.domain.repository.CommentRepository;
import vt.voyager.community_service.application.port.inbound.CommentPort;
import vt.voyager.community_service.application.usecase.CommentUseCase;
import vt.voyager.community_service.application.usecase.CommentRemovalUseCase;
import vt.voyager.community_service.application.usecase.CommentersUseCase;
import vt.voyager.community_service.application.usecase.PostPeopleUseCase;
import vt.voyager.community_service.application.port.inbound.PostPeoplePort;
import vt.voyager.community_service.application.usecase.CommentAccessUseCase;
import vt.voyager.community_service.application.port.outbound.CommentQueryPort;
import vt.voyager.community_service.domain.repository.ReactionRepository;
import vt.voyager.community_service.application.port.outbound.ReactionQueryPort;
import vt.voyager.community_service.application.port.inbound.ReactionPort;
import vt.voyager.community_service.application.usecase.ReactionUseCase;
import vt.voyager.community_service.domain.port.CirclePort;
import vt.voyager.community_service.application.usecase.PostViewUseCase;
import vt.voyager.community_service.application.usecase.PostUseCase;
import vt.voyager.community_service.application.usecase.PostShareUseCase;
import vt.voyager.community_service.application.usecase.PostAccessUseCase;
import vt.voyager.community_service.application.port.inbound.PostPort;
import vt.voyager.community_service.application.port.inbound.AttachmentPort;
import vt.voyager.community_service.application.port.inbound.ConversationPort;
import vt.voyager.community_service.application.port.inbound.GroupPort;
import vt.voyager.community_service.application.port.inbound.MessagePort;
import vt.voyager.community_service.application.port.inbound.SearchPort;
import vt.voyager.community_service.application.port.inbound.SessionPort;
import vt.voyager.community_service.application.port.inbound.SocialEventPort;
import vt.voyager.community_service.application.port.outbound.AttachmentQueryPort;
import vt.voyager.community_service.application.port.outbound.ConversationQueryPort;
import vt.voyager.community_service.application.port.outbound.MessageQueryPort;
import vt.voyager.community_service.application.port.outbound.SearchQueryPort;
import vt.voyager.community_service.application.usecase.AttachmentUseCase;
import vt.voyager.community_service.application.usecase.ConversationUseCase;
import vt.voyager.community_service.application.usecase.GroupUseCase;
import vt.voyager.community_service.application.usecase.MessageUseCase;
import vt.voyager.community_service.application.usecase.SearchUseCase;
import vt.voyager.community_service.application.usecase.SessionUseCase;
import vt.voyager.community_service.application.usecase.SocialEventUseCase;
import vt.voyager.community_service.domain.port.EventPublisherPort;
import vt.voyager.community_service.domain.port.MessageablePort;
import vt.voyager.community_service.domain.port.ObjectStoragePort;
import vt.voyager.community_service.domain.port.ReceiptSignalPort;
import vt.voyager.community_service.domain.port.ActionQuotaPort;
import vt.voyager.community_service.domain.port.TokenRevocationPort;
import vt.voyager.community_service.domain.port.UserDirectoryPort;
import vt.voyager.community_service.domain.repository.AttachmentRepository;
import vt.voyager.community_service.domain.repository.ConversationRepository;
import vt.voyager.community_service.domain.repository.MessageRepository;
import vt.voyager.community_service.domain.repository.VideoQuotaRepository;
import vt.voyager.community_service.application.usecase.PostFilesUseCase;
import vt.voyager.community_service.domain.repository.PostAttachmentRepository;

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
      PostShareUseCase shares,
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
      PostFilesUseCase postFiles,
      Clock clock) {
    return new AttachmentUseCase(
        conversations,
        attachments,
        attachmentQuery,
        storage,
        messageable,
        events,
        videos,
        postFiles,
        clock);
  }

  @Bean
  PostFilesUseCase postFiles(
      PostAttachmentRepository files,
      PostRepository posts,
      ObjectStoragePort storage,
      EventPublisherPort events,
      VideoQuotaRepository videos,
      Clock clock) {
    return new PostFilesUseCase(files, posts, storage, events, videos, clock);
  }

  @Bean
  SearchPort searchPort(
      ConversationRepository conversations,
      ConversationQueryPort conversationQuery,
      SearchQueryPort search,
      UserDirectoryPort directory) {
    return new SearchUseCase(conversations, conversationQuery, search, directory);
  }

  @Bean
  SessionPort sessionPort(TokenRevocationPort revocations) {
    return new SessionUseCase(revocations);
  }

  @Bean
  SocialEventPort socialEventPort(MessageablePort messageable, CirclePort circles) {
    return new SocialEventUseCase(messageable, circles);
  }

  @Bean
  PostAccessUseCase postAccess(
      PostRepository posts, CirclePort circles, UserDirectoryPort directory) {
    return new PostAccessUseCase(posts, circles, directory);
  }

  @Bean
  PostViewUseCase postViews(
      UserDirectoryPort directory,
      PostQueryPort queries,
      MentionUseCase mentions,
      ReactionQueryPort reactions) {
    return new PostViewUseCase(directory, queries, mentions, reactions);
  }

  @Bean
  CommentAccessUseCase commentAccess(
      PostAccessUseCase posts,
      CommentRepository comments,
      CommentQueryPort queries,
      CirclePort circles,
      UserDirectoryPort directory) {
    return new CommentAccessUseCase(posts, comments, queries, circles, directory);
  }

  @Bean
  CommentPort commentPort(
      PostAccessUseCase access,
      CommentAccessUseCase commentAccess,
      CommentRepository comments,
      PostRepository posts,
      CommentQueryPort queries,
      CirclePort circles,
      UserDirectoryPort directory,
      ActionQuotaPort quota,
      EventPublisherPort events,
      Clock clock,
      MentionUseCase mentions,
      CommentersUseCase commenters,
      PostFilesUseCase files,
      CommentRemovalUseCase removal,
      ReactionQueryPort reactionReads) {
    return new CommentUseCase(
        access,
        commentAccess,
        comments,
        posts,
        queries,
        circles,
        directory,
        quota,
        events,
        clock,
        mentions,
        commenters,
        files,
        removal,
        reactionReads);
  }

  @Bean
  CommentRemovalUseCase commentRemoval(
      CommentRepository comments,
      PostRepository posts,
      ReactionRepository reactions,
      PostFilesUseCase files,
      EventPublisherPort events) {
    return new CommentRemovalUseCase(comments, posts, reactions, files, events);
  }

  @Bean
  PostShareUseCase postShares(
      PostRepository posts,
      PostQueryPort query,
      PostAccessUseCase access,
      PostViewUseCase views) {
    return new PostShareUseCase(posts, query, access, views);
  }

  @Bean
  PostRemovalUseCase postRemoval(
      PostRepository posts,
      ReactionRepository reactions,
      CommentRepository comments,
      PostFilesUseCase files,
      PostShareUseCase shares) {
    return new PostRemovalUseCase(posts, reactions, comments, files, shares);
  }

  @Bean
  ReactionPort reactionPort(
      PostAccessUseCase access,
      PostRepository posts,
      ReactionRepository reactions,
      ReactionQueryPort reactionReads,
      ActionQuotaPort quota,
      EventPublisherPort events,
      UserDirectoryPort directory,
      Clock clock,
      CommentAccessUseCase commentAccess,
      CommentRepository comments,
      CirclePort circles) {
    return new ReactionUseCase(
        access,
        posts,
        reactions,
        reactionReads,
        quota,
        events,
        directory,
        clock,
        commentAccess,
        comments,
        circles);
  }

  @Bean
  PostWritePort postWritePort(
      PostRepository posts,
      PostQuotaRepository quotas,
      PostAccessUseCase access,
      PostViewUseCase views,
      PostRemovalUseCase removal,
      PostFilesUseCase files,
      PostTagsUseCase tags,
      PostShareUseCase shares,
      Clock clock,
      CommentersUseCase commenters) {
    return new PostWriteUseCase(
        posts, quotas, access, views, removal, files, tags, shares, clock, commenters);
  }

  @Bean
  PostPort postPort(PostAccessUseCase access, PostViewUseCase views) {
    return new PostUseCase(access, views);
  }

  @Bean
  ModerationPort moderationPort(
      PostAccessUseCase access,
      PostRepository posts,
      PostRemovalUseCase removal,
      CommentAccessUseCase commentAccess,
      CommentRepository comments,
      CommentRemovalUseCase commentRemoval,
      ContentRemovalRepository removals,
      EventPublisherPort events,
      Clock clock) {
    return new ModerationUseCase(
        access, posts, removal, commentAccess, comments, commentRemoval, removals, events, clock);
  }

  @Bean
  PostListUseCase postLists(PostViewUseCase views) {
    return new PostListUseCase(views);
  }

  @Bean
  FeedPort feedPort(
      PostAccessUseCase access,
      PostListUseCase pages,
      FeedQueryPort feed,
      UserDirectoryPort directory) {
    return new FeedUseCase(access, pages, feed, directory);
  }

  @Bean
  MentionUseCase mentionRules(UserDirectoryPort directory) {
    return new MentionUseCase(directory);
  }

  @Bean
  CommentersUseCase commenters(CommentQueryPort queries, UserDirectoryPort directory) {
    return new CommentersUseCase(queries, directory);
  }

  @Bean
  PostPeoplePort postPeoplePort(
      PostAccessUseCase access,
      CommentAccessUseCase commentAccess,
      CommentersUseCase commenters,
      UserDirectoryPort directory) {
    return new PostPeopleUseCase(access, commentAccess, commenters, directory);
  }

  @Bean
  PostTagsUseCase postTags(MentionUseCase mentions, EventPublisherPort events) {
    return new PostTagsUseCase(mentions, events);
  }

  @Bean
  HashtagPort hashtagPort(
      PostAccessUseCase access, PostListUseCase pages, PostQueryPort queries) {
    return new HashtagUseCase(access, pages, queries);
  }
}
