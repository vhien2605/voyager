package vt.voyager.place_service.domain.value;

import java.util.List;

/**
 * Quyết định của {@link MatchPolicy}. {@code outcome} là CREATED, MERGED hoặc AMBIGUOUS;
 * {@code target} là Place được gộp vào (MERGED); {@code reason} là luật gây mơ hồ; {@code matches}
 * là các Place liên quan.
 */
public record Match(CandidateOutcome outcome, PlaceId target, String reason, List<PlaceId> matches) {
  public Match {
    matches = List.copyOf(matches);
  }

  public static Match created() {
    return new Match(CandidateOutcome.CREATED, null, null, List.of());
  }

  public static Match merged(PlaceId target) {
    return new Match(CandidateOutcome.MERGED, target, null, List.of(target));
  }

  public static Match ambiguous(String reason, List<PlaceId> matches) {
    return new Match(CandidateOutcome.AMBIGUOUS, null, reason, matches);
  }
}
