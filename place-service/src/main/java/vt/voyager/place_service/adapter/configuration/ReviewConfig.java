package vt.voyager.place_service.adapter.configuration;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import vt.voyager.place_service.application.port.inbound.AccountLockPort;
import vt.voyager.place_service.application.port.inbound.HelpfulVotePort;
import vt.voyager.place_service.application.port.inbound.ReviewModerationPort;
import vt.voyager.place_service.application.port.inbound.ReviewQueryInPort;
import vt.voyager.place_service.application.port.inbound.ReviewWritePort;
import vt.voyager.place_service.application.port.inbound.SessionPort;
import vt.voyager.place_service.application.port.outbound.AuthorReviewQueryPort;
import vt.voyager.place_service.application.port.outbound.ReviewQueryPort;
import vt.voyager.place_service.application.usecase.AccountLockUseCase;
import vt.voyager.place_service.application.usecase.HelpfulVoteUseCase;
import vt.voyager.place_service.application.usecase.ReviewModerationUseCase;
import vt.voyager.place_service.application.usecase.ReviewQueryUseCase;
import vt.voyager.place_service.application.usecase.ReviewWriteUseCase;
import vt.voyager.place_service.application.usecase.SessionUseCase;
import vt.voyager.place_service.domain.port.AccountRecheckPort;
import vt.voyager.place_service.domain.port.ActionQuotaPort;
import vt.voyager.place_service.domain.port.BlockedUsersPort;
import vt.voyager.place_service.domain.port.EventPublisherPort;
import vt.voyager.place_service.domain.port.LockedUsersPort;
import vt.voyager.place_service.domain.port.PhotoStorage;
import vt.voyager.place_service.domain.port.ProfileAccessPort;
import vt.voyager.place_service.domain.port.TokenRevocationPort;
import vt.voyager.place_service.domain.port.UploadStoragePort;
import vt.voyager.place_service.domain.port.UserDirectoryPort;
import vt.voyager.place_service.domain.repository.ContributorRepository;
import vt.voyager.place_service.domain.repository.HelpfulVoteRepository;
import vt.voyager.place_service.domain.repository.PlaceRatingRepository;
import vt.voyager.place_service.domain.repository.PlaceRepository;
import vt.voyager.place_service.domain.repository.ReviewPhotoRepository;
import vt.voyager.place_service.domain.repository.ReviewRemovalRepository;
import vt.voyager.place_service.domain.repository.ReviewRepository;

/** Bean của phần đánh giá. */
@Configuration
public class ReviewConfig {

  @Bean
  ReviewWritePort reviewWritePort(
      PlaceRepository places,
      ReviewRepository reviews,
      PlaceRatingRepository ratings,
      ContributorRepository contributors,
      Clock clock,
      ReviewPhotoRepository photos,
      UploadStoragePort storage,
      EventPublisherPort events) {
    return new ReviewWriteUseCase(
        places, reviews, ratings, contributors, clock, photos, storage, events);
  }

  @Bean
  ReviewQueryInPort reviewQueryInPort(
      PlaceRepository places,
      ReviewRepository reviews,
      PlaceRatingRepository ratings,
      ReviewQueryPort pages,
      BlockedUsersPort blocked,
      UserDirectoryPort people,
      HelpfulVoteRepository votes,
      ProfileAccessPort profiles,
      AuthorReviewQueryPort written,
      PhotoStorage storage) {
    return new ReviewQueryUseCase(
        places, reviews, ratings, pages, blocked, people, votes, profiles, written, storage);
  }

  @Bean
  HelpfulVotePort helpfulVotePort(
      ReviewRepository reviews,
      HelpfulVoteRepository votes,
      ContributorRepository contributors,
      BlockedUsersPort blocked,
      ActionQuotaPort quota,
      Clock clock) {
    return new HelpfulVoteUseCase(reviews, votes, contributors, blocked, quota, clock);
  }

  @Bean
  ReviewModerationPort reviewModerationPort(
      PlaceRepository places,
      ReviewRepository reviews,
      ReviewPhotoRepository photos,
      PlaceRatingRepository ratings,
      ReviewRemovalRepository removals,
      EventPublisherPort events,
      Clock clock) {
    return new ReviewModerationUseCase(places, reviews, photos, ratings, removals, events, clock);
  }

  @Bean
  AccountLockPort accountLockPort(
      LockedUsersPort lockedUsers,
      ContributorRepository contributors,
      ReviewRepository reviews,
      PlaceRatingRepository ratings,
      AccountRecheckPort recheck,
      HelpfulVoteRepository votes) {
    return new AccountLockUseCase(lockedUsers, contributors, reviews, ratings, recheck, votes);
  }

  @Bean
  SessionPort sessionPort(TokenRevocationPort revocations) {
    return new SessionUseCase(revocations);
  }
}
