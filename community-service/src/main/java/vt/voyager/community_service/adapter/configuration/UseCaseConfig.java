package vt.voyager.community_service.adapter.configuration;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import vt.voyager.community_service.application.port.inbound.CommentPort;
import vt.voyager.community_service.application.port.inbound.FeedPort;
import vt.voyager.community_service.application.port.inbound.HashtagPort;
import vt.voyager.community_service.application.port.inbound.ModerationPort;
import vt.voyager.community_service.application.port.inbound.PostPeoplePort;
import vt.voyager.community_service.application.port.inbound.PostPort;
import vt.voyager.community_service.application.port.inbound.PostWritePort;
import vt.voyager.community_service.application.port.inbound.ReactionPort;
import vt.voyager.community_service.application.port.inbound.SessionPort;
import vt.voyager.community_service.application.port.inbound.SocialEventPort;
import vt.voyager.community_service.application.port.outbound.CommentQueryPort;
import vt.voyager.community_service.application.port.outbound.BackgroundRankingPort;
import vt.voyager.community_service.application.port.outbound.FeedProfilePort;
import vt.voyager.community_service.application.port.outbound.FeedSignalsPort;
import vt.voyager.community_service.application.port.outbound.OpeningStorePort;
import vt.voyager.community_service.application.port.outbound.FeedQueryPort;
import vt.voyager.community_service.application.port.outbound.PostQueryPort;
import vt.voyager.community_service.application.port.outbound.ReactionQueryPort;
import vt.voyager.community_service.application.usecase.CommentAccessUseCase;
import vt.voyager.community_service.application.usecase.CommentRemovalUseCase;
import vt.voyager.community_service.application.usecase.CommentUseCase;
import vt.voyager.community_service.application.usecase.CommentersUseCase;
import vt.voyager.community_service.application.usecase.FeedOpeningUseCase;
import vt.voyager.community_service.application.usecase.FeedUseCase;
import vt.voyager.community_service.application.usecase.HashtagUseCase;
import vt.voyager.community_service.application.usecase.MentionUseCase;
import vt.voyager.community_service.application.usecase.ModerationUseCase;
import vt.voyager.community_service.application.usecase.PostAccessUseCase;
import vt.voyager.community_service.application.usecase.PostFilesUseCase;
import vt.voyager.community_service.application.usecase.PostListUseCase;
import vt.voyager.community_service.application.usecase.PostPeopleUseCase;
import vt.voyager.community_service.application.usecase.PostRemovalUseCase;
import vt.voyager.community_service.application.usecase.PostShareUseCase;
import vt.voyager.community_service.application.usecase.PostTagsUseCase;
import vt.voyager.community_service.application.usecase.PostUseCase;
import vt.voyager.community_service.application.usecase.PostViewUseCase;
import vt.voyager.community_service.application.usecase.PostWriteUseCase;
import vt.voyager.community_service.application.usecase.PublishingUseCase;
import vt.voyager.community_service.application.usecase.ReactionUseCase;
import vt.voyager.community_service.application.usecase.SessionUseCase;
import vt.voyager.community_service.application.usecase.SocialEventUseCase;
import vt.voyager.community_service.domain.port.ActionQuotaPort;
import vt.voyager.community_service.domain.port.CirclePort;
import vt.voyager.community_service.domain.port.EventPublisherPort;
import vt.voyager.community_service.domain.port.ObjectStoragePort;
import vt.voyager.community_service.domain.port.TokenRevocationPort;
import vt.voyager.community_service.domain.port.UserDirectoryPort;
import vt.voyager.community_service.domain.repository.CommentRepository;
import vt.voyager.community_service.domain.repository.ContentRemovalRepository;
import vt.voyager.community_service.domain.repository.PostAttachmentRepository;
import vt.voyager.community_service.domain.repository.PostQuotaRepository;
import vt.voyager.community_service.domain.repository.PostRepository;
import vt.voyager.community_service.domain.repository.PublishingRepository;
import vt.voyager.community_service.domain.repository.ReactionRepository;
import vt.voyager.community_service.domain.repository.VideoQuotaRepository;
import vt.voyager.community_service.application.port.inbound.HashtagModerationPort;
import vt.voyager.community_service.application.port.inbound.HashtagSearchPort;
import vt.voyager.community_service.application.port.inbound.IndexSourcePort;
import vt.voyager.community_service.application.port.inbound.PostSearchPort;
import vt.voyager.community_service.application.port.outbound.IndexSourceQueryPort;
import vt.voyager.community_service.application.port.outbound.RankedPostsStorePort;
import vt.voyager.community_service.application.port.outbound.SearchIndexPort;
import vt.voyager.community_service.application.port.outbound.SearchReadPort;
import vt.voyager.community_service.application.usecase.HashtagModerationUseCase;
import vt.voyager.community_service.application.usecase.HashtagSearchUseCase;
import vt.voyager.community_service.application.usecase.IndexSourceUseCase;
import vt.voyager.community_service.application.usecase.PostSearchUseCase;
import vt.voyager.community_service.domain.port.LockedUsersPort;
import vt.voyager.community_service.domain.repository.HashtagModerationRepository;

@Configuration
public class UseCaseConfig {

  @Bean
  Clock clock() {
    return Clock.systemUTC();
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
  SessionPort sessionPort(TokenRevocationPort revocations) {
    return new SessionUseCase(revocations);
  }

  @Bean
  SocialEventPort socialEventPort(CirclePort circles) {
    return new SocialEventUseCase(circles);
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
      ReactionQueryPort reactions,
      PublishingRepository publishings) {
    return new PostViewUseCase(directory, queries, mentions, reactions, publishings);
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
      PostViewUseCase views,
      EventPublisherPort events) {
    return new PostShareUseCase(posts, query, access, views, events);
  }

  @Bean
  PostRemovalUseCase postRemoval(
      PostRepository posts,
      ReactionRepository reactions,
      CommentRepository comments,
      PostFilesUseCase files,
      PostShareUseCase shares,
      EventPublisherPort events) {
    return new PostRemovalUseCase(posts, reactions, comments, files, shares, events);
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
      CommentersUseCase commenters,
      PublishingUseCase publishing) {
    return new PostWriteUseCase(
        posts, quotas, access, views, removal, files, tags, shares, clock, commenters, publishing);
  }

  @Bean
  PublishingUseCase publishing(
      PostRepository posts,
      PublishingRepository publishings,
      PostQuotaRepository quotas,
      PostAccessUseCase access,
      PostViewUseCase views,
      PostFilesUseCase files,
      PostTagsUseCase tags,
      PostShareUseCase shares,
      PostRemovalUseCase removal,
      EventPublisherPort events,
      Clock clock) {
    return new PublishingUseCase(
        posts, publishings, quotas, access, views, files, tags, shares, removal, events, clock);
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
  FeedOpeningUseCase feedOpening(
      FeedProfilePort profiles,
      FeedSignalsPort signals,
      SearchIndexPort index,
      LockedUsersPort lockedUsers,
      PostQueryPort posts,
      Clock clock,
      PostAccessUseCase access,
      RankedPostsStorePort rankings,
      BackgroundRankingPort background) {
    return new FeedOpeningUseCase(
        profiles, signals, index, lockedUsers, posts, clock, access, rankings, background);
  }

  @Bean
  FeedPort feedPort(
      PostAccessUseCase access,
      PostListUseCase pages,
      PostViewUseCase views,
      FeedQueryPort feed,
      PostQueryPort posts,
      UserDirectoryPort directory,
      FeedOpeningUseCase opening,
      OpeningStorePort openings) {
    return new FeedUseCase(access, pages, views, feed, posts, directory, opening, openings);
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

  // Tìm bài, hashtag và nội dung cho chỉ mục.

  @Bean
  PostSearchPort postSearchPort(
      PostAccessUseCase access,
      PostViewUseCase views,
      SearchIndexPort index,
      SearchReadPort read,
      ActionQuotaPort quota,
      Clock clock) {
    return new PostSearchUseCase(access, views, index, read, quota, clock);
  }

  @Bean
  HashtagSearchPort hashtagSearchPort(
      SearchIndexPort index,
      SearchReadPort read,
      HashtagModerationRepository moderations,
      LockedUsersPort lockedUsers,
      ActionQuotaPort quota,
      Clock clock) {
    return new HashtagSearchUseCase(index, read, moderations, lockedUsers, quota, clock);
  }

  @Bean
  HashtagModerationPort hashtagModerationPort(
      HashtagModerationRepository moderations, Clock clock) {
    return new HashtagModerationUseCase(moderations, clock);
  }

  @Bean
  IndexSourcePort indexSourcePort(
      IndexSourceQueryPort queries, LockedUsersPort lockedUsers, Clock clock) {
    return new IndexSourceUseCase(queries, lockedUsers, clock);
  }
}
