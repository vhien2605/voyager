package vt.voyager.place_service.domain.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.value.CandidateOutcome;
import vt.voyager.place_service.domain.value.Coordinates;
import vt.voyager.place_service.domain.value.Match;
import vt.voyager.place_service.domain.value.MatchPolicy;
import vt.voyager.place_service.domain.value.NearbyPlace;
import vt.voyager.place_service.domain.value.PlaceId;

/** TC-009, TC-010: luật REF, WIKIDATA, SEED_NAME, NAME_NEAR, SIMILAR_NEAR (ADR-012). */
class MatchPolicyTest {
  private static final MatchPolicy POLICY = new MatchPolicy(150, 0.6);
  private static final Coordinates AT = new Coordinates(16.0, 108.2);
  /** Một mét theo vĩ độ trên bán kính 6.371 km. */
  private static final double METER = 1 / 6_371_000d * 180 / Math.PI;

  private static PlaceId id(int n) {
    return new PlaceId(new UUID(0, n));
  }

  private static Coordinates north(double meters) {
    return new Coordinates(AT.latitude() + meters * METER, AT.longitude());
  }

  private static NearbyPlace place(int n, String nameKey, boolean seed, Coordinates at, String osmRef) {
    return new NearbyPlace(id(n), nameKey, seed, at, osmRef, 0);
  }

  private static Match decide(
      String wikidata,
      Optional<NearbyPlace> byRef,
      Optional<NearbyPlace> byWikidata,
      List<NearbyPlace> seeds,
      List<NearbyPlace> nearby) {
    return POLICY.decide("node/1", "quan mot", AT, wikidata, byRef, byWikidata, seeds, nearby);
  }

  @Test
  void refMatchMergesFirst() {
    var s = place(1, "banh mi phuong", true, null, "node/1");
    var match = decide(null, Optional.of(s), Optional.empty(), List.of(s), List.of());
    assertThat(match).isEqualTo(Match.merged(id(1)));
  }

  @Test
  void wikidataMergesOnlyWhenThePlaceHasNoOsmRef() {
    var t = place(3, "t", true, AT, null);
    assertThat(decide("Q5", Optional.empty(), Optional.of(t), List.of(), List.of()))
        .isEqualTo(Match.merged(id(3)));
    var u = place(4, "u", true, AT, "way/1");
    var conflict = decide("Q6", Optional.empty(), Optional.of(u), List.of(), List.of());
    assertThat(conflict.outcome()).isEqualTo(CandidateOutcome.AMBIGUOUS);
    assertThat(conflict.reason()).isEqualTo(MatchPolicy.CONFLICTING_REF);
    assertThat(conflict.matches()).containsExactly(id(4));
  }

  @Test
  void wikidataPlaceIsIgnoredWithoutACandidateWikidata() {
    var t = place(3, "t", true, AT, null);
    assertThat(decide(null, Optional.empty(), Optional.of(t), List.of(), List.of()).outcome())
        .isEqualTo(CandidateOutcome.CREATED);
  }

  @Test
  void seedWithoutCoordinatesBlocksTheSameName() {
    var seed = place(5, "quan mot", true, null, null);
    var match = decide(null, Optional.empty(), Optional.empty(), List.of(seed), List.of());
    assertThat(match.reason()).isEqualTo(MatchPolicy.SEED_NAME);
    assertThat(match.matches()).containsExactly(id(5));
  }

  @Test
  void seedNearbyWithoutOsmRefMerges() {
    var seed = place(6, "quan mot", true, north(120), null);
    assertThat(decide(null, Optional.empty(), Optional.empty(), List.of(seed), List.of(seed)))
        .isEqualTo(Match.merged(id(6)));
  }

  @Test
  void distanceBoundaryIsInclusiveAtOneHundredFiftyMeters() {
    var at150 = place(7, "quan mot", true, north(149.99), null);
    assertThat(decide(null, Optional.empty(), Optional.empty(), List.of(at150), List.of()))
        .isEqualTo(Match.merged(id(7)));
    var at150_1 = place(8, "quan mot", true, north(150.1), null);
    assertThat(decide(null, Optional.empty(), Optional.empty(), List.of(at150_1), List.of()).reason())
        .isEqualTo(MatchPolicy.SEED_NAME);
  }

  @Test
  void seedWithAnOsmRefOrSeveralSeedsAreAmbiguous() {
    var linked = place(9, "quan mot", true, AT, "node/2");
    assertThat(decide(null, Optional.empty(), Optional.empty(), List.of(linked), List.of()).reason())
        .isEqualTo(MatchPolicy.SEED_NAME);
    var a = place(10, "quan mot", true, AT, null);
    var b = place(11, "quan mot", true, AT, null);
    assertThat(decide(null, Optional.empty(), Optional.empty(), List.of(a, b), List.of()).matches())
        .containsExactly(id(10), id(11));
  }

  @Test
  void nameNearMergesOneAndBlocksMany() {
    var one = place(12, "quan mot", false, north(80), "node/7");
    assertThat(decide(null, Optional.empty(), Optional.empty(), List.of(), List.of(one)))
        .isEqualTo(Match.merged(id(12)));
    var left = place(13, "quan mot", false, north(-50), null);
    var right = place(14, "quan mot", false, north(50), null);
    var far = place(15, "quan mot", false, north(400), null);
    var noCoordinates = place(16, "quan mot", false, null, null);
    var match =
        decide(null, Optional.empty(), Optional.empty(), List.of(), List.of(left, right, far, noCoordinates));
    assertThat(match.reason()).isEqualTo(MatchPolicy.MULTIPLE_MATCHES);
    assertThat(match.matches()).containsExactly(id(13), id(14));
  }

  @Test
  void similarNameNearbyIsAmbiguous() {
    var similar = new NearbyPlace(id(17), "quan mot 2", false, north(20), null, 0.7);
    var notSimilar = new NearbyPlace(id(18), "pho co", false, north(20), null, 0.1);
    var similarFar = new NearbyPlace(id(19), "quan mot 3", false, north(300), null, 0.9);
    var match =
        decide(null, Optional.empty(), Optional.empty(), List.of(), List.of(similar, notSimilar, similarFar));
    assertThat(match.reason()).isEqualTo(MatchPolicy.SIMILAR_NAME);
    assertThat(match.matches()).containsExactly(id(17));
    assertThat(decide(null, Optional.empty(), Optional.empty(), List.of(), List.of(notSimilar, similarFar)))
        .isEqualTo(Match.created());
  }

  @Test
  void distanceIsAboutOneHundredElevenKilometersPerDegree() {
    double d = MatchPolicy.distanceM(new Coordinates(16, 108), new Coordinates(17, 108));
    assertThat(d).isBetween(111_000d, 111_400d);
    assertThat(POLICY.maxDistanceM()).isEqualTo(150);
    assertThat(POLICY.near(AT, north(100))).isTrue();
  }
}
