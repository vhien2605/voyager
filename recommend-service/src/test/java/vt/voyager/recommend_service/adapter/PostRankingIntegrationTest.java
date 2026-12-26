package vt.voyager.recommend_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** TC-014: công thức của ADR-007, so từng cặp bài chỉ khác một yếu tố. */
class PostRankingIntegrationTest extends PostTestSupport {
  private final Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);

  private FakeCommunityService.Post post(Duration age, String text, String... tags) {
    var post = new FakeCommunityService.Post().text(text, tags);
    post.createdAt = now.minus(age);
    return COMMUNITY.add(post);
  }

  private FakeCommunityService.Post post(Duration age) {
    return post(age, "");
  }

  private static Map<String, Object> noSignals() {
    var request = new LinkedHashMap<String, Object>();
    for (String list :
        List.of(
            "interests",
            "styles",
            "hashtags",
            "authors",
            "friendPosts",
            "excludedAuthorIds",
            "excludedPostIds")) {
      request.put(list, List.of());
    }
    request.put("size", 500);
    return request;
  }

  private List<UUID> ranked(Map<String, Object> request) {
    reread();
    refresh("posts");
    var ids = new ArrayList<UUID>();
    for (JsonNode id : ok("recommendations/posts", request).path("postIds")) {
      ids.add(UUID.fromString(id.asString()));
    }
    return ids;
  }

  /** {@code better} phải đứng trước dù {@code plain} mới hơn một chút. */
  private void first(Map<String, Object> request, FakeCommunityService.Post better) {
    assertThat(ranked(request).getFirst()).isEqualTo(better.id);
    COMMUNITY.reset();
  }

  @Test
  void eachSignalPutsItsPostAheadOfAnOtherwiseEqualNewerOne() {
    var request = noSignals();
    request.put("interests", List.of("BEACH"));
    var beach = post(Duration.ofHours(2), "tắm biển");
    post(Duration.ofHours(1));
    first(request, beach);

    request = noSignals();
    request.put("styles", List.of("CULTURE"));
    var temple = post(Duration.ofHours(2), "đi chùa");
    post(Duration.ofHours(1));
    first(request, temple);

    request = noSignals();
    request.put("hashtags", List.of("vui"));
    var tagged = post(Duration.ofHours(2), "", "vui");
    post(Duration.ofHours(1));
    first(request, tagged);

    request = noSignals();
    var known = post(Duration.ofHours(2));
    request.put("authors", List.of(known.authorId.toString()));
    post(Duration.ofHours(1));
    first(request, known);

    request = noSignals();
    var liked = post(Duration.ofHours(2));
    request.put("friendPosts", List.of(liked.id.toString()));
    post(Duration.ofHours(1));
    first(request, liked);
  }

  @Test
  void anInterestWeighsMoreThanAStyleAndTwoSignalsMoreThanOneInterest() {
    var request = noSignals();
    request.put("interests", List.of("BEACH"));
    request.put("styles", List.of("CULTURE"));
    var beach = post(Duration.ofHours(2), "tắm biển");
    var temple = post(Duration.ofHours(1), "đi chùa");
    assertThat(ranked(request)).containsExactly(beach.id, temple.id);
    COMMUNITY.reset();

    request = noSignals();
    request.put("interests", List.of("BEACH"));
    request.put("hashtags", List.of("vui"));
    var both = post(Duration.ofHours(2), "", "vui");
    request.put("authors", List.of(both.authorId.toString()));
    var one = post(Duration.ofHours(1), "tắm biển");
    assertThat(ranked(request)).containsExactly(both.id, one.id);
  }

  @Test
  void twoDaysOfAgeNeedDoubleThePeopleCountingTheAuthor() {
    var today = post(Duration.ZERO);
    today.people = 1;
    var old = post(Duration.ofDays(2));
    old.people = 4;
    assertThat(ranked(noSignals())).containsExactly(old.id, today.id);

    old.people = 2;
    old.version = 2;
    assertThat(ranked(noSignals())).containsExactly(today.id, old.id);
  }

  @Test
  void fittingAndPopularAlternate() {
    var fits = post(Duration.ofDays(9), "tắm biển");
    var fitsToo = post(Duration.ofDays(10), "tắm biển");
    var popular = post(Duration.ZERO);
    popular.people = 1_000;
    var fresh = post(Duration.ofHours(1));
    fresh.people = 500;
    var request = noSignals();
    request.put("interests", List.of("BEACH"));

    assertThat(ranked(request)).containsExactly(fits.id, popular.id, fitsToo.id, fresh.id);
  }

  @Test
  void onlyLivePublicUnsharedRecentPostsNotExcluded() {
    var kept = post(Duration.ofDays(29));
    post(Duration.ofDays(31));
    post(Duration.ZERO).published = false;
    post(Duration.ZERO).broken = true;
    post(Duration.ZERO).shared = true;
    post(Duration.ZERO).visibility = "FRIENDS";
    post(Duration.ZERO).visibility = "ONLY_ME";
    var author = post(Duration.ZERO);
    var seen = post(Duration.ZERO);
    var request = noSignals();
    request.put("excludedAuthorIds", List.of(author.authorId.toString()));
    request.put("excludedPostIds", List.of(seen.id.toString()));

    assertThat(ranked(request)).containsExactly(kept.id);
  }

  @Test
  void atMostFiveHundredAndAFewPerAuthorAmongTen() {
    var busy = UUID.randomUUID();
    var theirs = new ArrayList<UUID>();
    for (int i = 0; i < 30; i++) {
      var post = post(Duration.ofMinutes(i));
      post.authorId = busy;
      theirs.add(post.id);
    }
    for (int i = 0; i < 480; i++) {
      post(Duration.ofHours(1).plusMinutes(i));
    }

    var ids = ranked(noSignals());

    assertThat(ids).hasSize(500).doesNotHaveDuplicates();
    assertThat(ids.subList(0, 10).stream().filter(theirs::contains).count()).isEqualTo(2);
  }

  @Test
  void wrongCallersAndUnknownNamesAreRefused() {
    assertThat(call("recommendations/posts", null, noSignals()).statusCode()).isEqualTo(401);
    assertThat(
            call("recommendations/posts", TestKeys.token("posts.index.read"), noSignals())
                .statusCode())
        .isEqualTo(403);
    var request = noSignals();
    request.put("styles", List.of("LAZY"));
    assertThat(
            call("recommendations/posts", TestKeys.token(SEARCH_SCOPE), request).statusCode())
        .isEqualTo(400);
  }
}
