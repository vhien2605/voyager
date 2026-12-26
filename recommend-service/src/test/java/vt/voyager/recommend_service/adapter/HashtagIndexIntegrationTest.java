package vt.voyager.recommend_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** TC-011, phần của recommend-service. */
class HashtagIndexIntegrationTest extends PostTestSupport {

  private List<String> tags(String path, Map<String, Object> request) {
    var found = new ArrayList<String>();
    for (JsonNode item : ok(path, request).path("items")) {
      found.add(item.path("tag").asString() + ":" + item.path("people").asInt());
    }
    return found;
  }

  private List<String> suggest(String prefix, String... excluded) {
    return tags(
        "search/hashtags",
        Map.of("prefix", prefix, "excludedTags", List.of(excluded), "size", 50));
  }

  private List<String> trending(int size, String... excluded) {
    return tags(
        "search/trending",
        Map.of("excludedTags", List.of(excluded), "minPeople", 3, "size", size));
  }

  @Test
  void suggestionsStartWithTheTextAndMostPeopleComeFirst() {
    COMMUNITY.tag("danang", 5, 1.0);
    COMMUNITY.tag("dalat", 9, 2.0);
    COMMUNITY.tag("dao", 5, 3.0);
    COMMUNITY.tag("dang", 0, 0);
    COMMUNITY.tag("hue", 50, 9.0);

    hashtagSync.sync();

    assertThat(suggest("da")).containsExactly("dalat:9", "danang:5", "dao:5", "dang:0");
    assertThat(suggest("da", "dalat", "dao")).containsExactly("danang:5", "dang:0");
  }

  @Test
  void trendingNeedsThreePeopleAndGoesByScore() {
    COMMUNITY.tag("hai", 2, 9.0);
    COMMUNITY.tag("ba", 3, 1.0);
    COMMUNITY.tag("cu", 9, 1.5);
    COMMUNITY.tag("moi", 4, 4.0);
    COMMUNITY.tag("an", 3, 1.0);

    hashtagSync.sync();

    assertThat(trending(50)).containsExactly("moi:4", "cu:9", "an:3", "ba:3");
    assertThat(trending(2, "moi")).containsExactly("cu:9", "an:3");
  }

  @Test
  void everyPageIsReadAndTagsNoLongerAtTheSourceAreRemovedUnlessThePassFails() {
    for (int i = 0; i < 1_200; i++) {
      COMMUNITY.tag("the" + i, 1, 1);
    }
    COMMUNITY.pages.set(0);
    hashtagSync.sync();
    // Trang 250 thẻ: câu đếm của một trang đủ nhỏ.
    assertThat(COMMUNITY.pages.get()).isEqualTo(5);
    assertThat(suggest("the1199")).containsExactly("the1199:1");

    COMMUNITY.tags.remove("the1199");
    COMMUNITY.pages.set(0);
    COMMUNITY.failFromPage = 2;
    assertThatThrownBy(hashtagSync::sync).isInstanceOf(RuntimeException.class);
    refresh("hashtags");
    assertThat(suggest("the1199")).containsExactly("the1199:1");

    COMMUNITY.failFromPage = 0;
    hashtagSync.sync();
    assertThat(suggest("the1199")).isEmpty();
  }

  @Test
  void aSlowPageOfCountsIsStillRead() {
    COMMUNITY.tag("cham", 4, 1.0);
    COMMUNITY.activityDelayMillis = 3_000;

    hashtagSync.sync();

    assertThat(suggest("cham")).containsExactly("cham:4");
  }

  @Test
  void beforeTheFirstPassTheTagsAreUnavailable() {
    var response =
        call(
            "search/trending",
            TestKeys.token(SEARCH_SCOPE),
            Map.of("excludedTags", List.of(), "minPeople", 3, "size", 5));

    assertThat(response.statusCode()).isEqualTo(503);
    assertThat(response.body()).contains("SEARCH_UNAVAILABLE");
  }
}
