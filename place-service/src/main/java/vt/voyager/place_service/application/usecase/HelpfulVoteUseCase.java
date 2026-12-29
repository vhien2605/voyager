package vt.voyager.place_service.application.usecase;

import java.time.Clock;
import lombok.RequiredArgsConstructor;
import vt.voyager.place_service.application.dto.VoteResult;
import vt.voyager.place_service.application.port.inbound.HelpfulVotePort;
import vt.voyager.place_service.domain.aggregate.HelpfulVote;
import vt.voyager.place_service.domain.aggregate.Review;
import vt.voyager.place_service.domain.exception.ReviewUnavailableException;
import vt.voyager.place_service.domain.exception.VoteLimitException;
import vt.voyager.place_service.domain.port.ActionQuotaPort;
import vt.voyager.place_service.domain.port.BlockedUsersPort;
import vt.voyager.place_service.domain.repository.ContributorRepository;
import vt.voyager.place_service.domain.repository.HelpfulVoteRepository;
import vt.voyager.place_service.domain.repository.ReviewRepository;
import vt.voyager.place_service.domain.value.ActionLimit;
import vt.voyager.place_service.domain.value.HelpfulChoice;
import vt.voyager.place_service.domain.value.ReviewId;
import vt.voyager.place_service.domain.value.UserId;

/** Có, Không, bỏ. Thứ tự khoá: Contributor, Review, rồi dòng lượt. */
@RequiredArgsConstructor
public class HelpfulVoteUseCase implements HelpfulVotePort {
  private final ReviewRepository reviews;
  private final HelpfulVoteRepository votes;
  private final ContributorRepository contributors;
  private final BlockedUsersPort blocked;
  private final ActionQuotaPort quota;
  private final Clock clock;

  @Override
  public void check(UserId voter, ReviewId id) {
    var review = shown(reviews.findById(id).orElseThrow(ReviewUnavailableException::new));
    review.requireVoter(voter);
    // Không nói là bị chặn: cùng một câu trả lời với đánh giá không còn.
    if (blocked.blockedWith(voter).contains(review.authorId())) {
      throw new ReviewUnavailableException();
    }
    quota
        .take(ActionLimit.VOTE, voter, clock.instant())
        .ifPresent(
            retryAt -> {
              throw new VoteLimitException(retryAt);
            });
  }

  @Override
  public VoteResult vote(UserId voter, ReviewId id, HelpfulChoice choice) {
    contributors.lock(voter).requireActive();
    var review = shown(reviews.lock(id).orElseThrow(ReviewUnavailableException::new));
    review.requireVoter(voter);
    var existing = votes.find(id, voter);
    int yes = existing.map(HelpfulVote::countsYes).orElse(0);
    int no = existing.map(HelpfulVote::countsNo).orElse(0);
    int newYes = 0;
    int newNo = 0;
    if (choice == null) {
      existing.ifPresent(votes::delete);
    } else {
      var vote = existing.orElseGet(() -> HelpfulVote.cast(id, voter, choice));
      vote.change(choice);
      if (existing.isPresent()) {
        votes.save(vote);
      } else {
        votes.add(vote);
      }
      newYes = vote.countsYes();
      newNo = vote.countsNo();
    }
    if (newYes != yes || newNo != no) {
      reviews.addHelpful(id, newYes - yes, newNo - no);
    }
    return new VoteResult(review.helpfulCount() + newYes - yes, choice);
  }

  private static Review shown(Review review) {
    if (review.hidden()) {
      throw new ReviewUnavailableException();
    }
    return review;
  }
}
