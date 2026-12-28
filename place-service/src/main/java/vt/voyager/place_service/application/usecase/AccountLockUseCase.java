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
import vt.voyager.place_service.domain.repository.PlaceRatingRepository;
import vt.voyager.place_service.domain.repository.ReviewRepository;
import vt.voyager.place_service.domain.value.UserId;

/** Theo trạng thái khoá ở user-service (ADR-002). Thứ tự khoá: Contributor, Review, dòng điểm. */
@RequiredArgsConstructor
public class AccountLockUseCase implements AccountLockPort {
  private final LockedUsersPort lockedUsers;
  private final ContributorRepository contributors;
  private final ReviewRepository reviews;
  private final PlaceRatingRepository ratings;
  private final AccountRecheckPort recheck;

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
    var written = reviews.lockByAuthor(user);
    for (var review : written) {
      if (locked) {
        review.hide();
      } else {
        review.show();
      }
      reviews.save(review);
    }
    // Lượt hữu ích của người này được đếm lại ở đây (FR-007), trước khi khoá dòng điểm.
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
