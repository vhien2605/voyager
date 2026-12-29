package vt.voyager.place_service.adapter.inbound.facade;

import java.util.Arrays;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.VoteResponse;
import vt.voyager.place_service.application.port.inbound.HelpfulVotePort;
import vt.voyager.place_service.domain.exception.InvalidReviewException;
import vt.voyager.place_service.domain.value.HelpfulChoice;
import vt.voyager.place_service.domain.value.ReviewId;
import vt.voyager.place_service.domain.value.UserId;

@Component
@RequiredArgsConstructor
public class HelpfulVoteFacade {
  private final HelpfulVotePort votes;
  private final TransactionTemplate tx;

  public VoteResponse choose(UUID user, UUID reviewId, String choice) {
    var wanted =
        Arrays.stream(HelpfulChoice.values())
            .filter(it -> it.name().equals(choice))
            .findFirst()
            .orElseThrow(() -> new InvalidReviewException("choice", "Chọn YES hoặc NO"));
    return vote(user, reviewId, wanted);
  }

  public VoteResponse clear(UUID user, UUID reviewId) {
    return vote(user, reviewId, null);
  }

  private VoteResponse vote(UUID user, UUID reviewId, HelpfulChoice choice) {
    var voter = new UserId(user);
    var id = new ReviewId(reviewId);
    votes.check(voter, id);
    var result = tx.execute(status -> votes.vote(voter, id, choice));
    return new VoteResponse(
        result.helpfulCount(), result.myVote() == null ? null : result.myVote().name());
  }
}
