package vt.voyager.place_service.application.usecase;

import java.util.Comparator;
import java.util.HashSet;
import lombok.RequiredArgsConstructor;
import vt.voyager.place_service.application.port.inbound.AccountLockPort;
import vt.voyager.place_service.domain.aggregate.Review;
import vt.voyager.place_service.domain.exception.AccountDirectoryUnavailableException;
import vt.voyager.place_service.domain.port.AccountRecheckPort;
import vt.voyager.place_service.domain.port.LockedUsersPort;
import vt.voyager.place_service.domain.repository.ContributorRepository;
import vt.voyager.place_service.domain.repository.HelpfulVoteRepository;
import vt.voyager.place_service.domain.repository.PlaceRatingRepository;
import vt.voyager.place_service.domain.repository.ReviewRepository;
import vt.voyager.place_service.domain.value.UserId;

/** Theo trạng thái khoá ở user-service (ADR-002). Thứ tự khoá: Contributor, Review, lượt, điểm. */
@RequiredArgsConstructor
public class AccountLockUseCase implements AccountLockPort {
  private final LockedUsersPort lockedUsers;
  private final ContributorRepository contributors;
  private final ReviewRepository reviews;
  private final PlaceRatingRepository ratings;
  private final AccountRecheckPort recheck;
  private final HelpfulVoteRepository votes;

  @Override
  public boolean isLocked(UserId user) {
    return lockedUsers.locked().contains(user);
  }

  @Override
  public void apply(UserId user, boolean locked) {
    var contributor = contributors.lock(user);
    if (contributor.locked() == locked) {
      return;
    }
    if (locked) {
      contributor.lock();
    } else {
      contributor.unlock();
    }
    contributors.save(contributor);
    var involved = reviews.lockByAuthorOrVoter(user);
    recount(user, locked);
    var written = involved.stream().filter(it -> it.authorId().equals(user)).toList();
    for (var review : written) {
      if (locked) {
        review.hide();
      } else {
        review.show();
      }
      reviews.save(review);
    }
    var byPlace =
        written.stream()
            .sorted(Comparator.comparing((Review it) -> it.placeId().value().toString()))
            .toList();
    for (var review : byPlace) {
      var rating = ratings.lock(review.placeId());
      if (locked) {
        rating.remove(review.scores());
      } else {
        rating.add(review.scores());
      }
      ratings.save(rating);
    }
  }

  /** Ẩn hoặc hiện lượt hữu ích của người này và sửa số đếm của từng đánh giá (đã khoá). */
  private void recount(UserId user, boolean locked) {
    for (var vote : votes.lockByVoter(user)) {
      int yes = vote.countsYes();
      int no = vote.countsNo();
      if (locked) {
        vote.hide();
      } else {
        vote.show();
      }
      votes.save(vote);
      reviews.addHelpful(vote.reviewId(), vote.countsYes() - yes, vote.countsNo() - no);
    }
  }

  @Override
  public void sweep() {
    java.util.Set<UserId> now;
    try {
      now = lockedUsers.locked();
    } catch (AccountDirectoryUnavailableException e) {
      return;
    }
    var stored = contributors.lockedIds();
    var differs = new HashSet<>(now);
    differs.addAll(stored);
    differs.removeIf(it -> now.contains(it) && stored.contains(it));
    differs.forEach(recheck::request);
  }
}
