package vt.voyager.recommend_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class PostSearchApiIntegrationTest extends PostTestSupport {

  private FakeCommunityService.Post post(String visibility, String text) {
    var post = new FakeCommunityService.Post().text(text);
    post.visibility = visibility;
    return COMMUNITY.add(post);
  }

  @Test
  void allWordsAndOnlyWhatTheViewerMaySee() {
    var open = post("PUBLIC", "Đà Nẵng mùa hè");
    var friends = post("FRIENDS", "Đà Nẵng của bạn");
    var mine = post("ONLY_ME", "Đà Nẵng riêng tôi");
    var blocked = post("PUBLIC", "Đà Nẵng bị chặn");
    post("ONLY_ME", "Đà Nẵng riêng người khác");
    post("FRIENDS", "Đà Nẵng người lạ");
    post("PUBLIC", "Đà Lạt");
    reread();
    refresh("posts");

    var request = searchRequest(mine.authorId, "da", "nang");
    request.put("friendIds", List.of(friends.authorId.toString()));
    request.put("excludedAuthorIds", List.of(blocked.authorId.toString()));

    assertThat(searched(request)).containsExactlyInAnyOrder(open.id, friends.id, mine.id);
    // Trọn từ, không khớp một phần.
    assertThat(found("nan")).isEmpty();
  }

  @Test
  void newestFirstExactToTheMicrosecondAcrossPages() {
    var base = Instant.parse("2026-01-01T00:00:00Z");
    var expected = new ArrayList<UUID>();
    for (int i = 0; i < 5; i++) {
      var post = post("PUBLIC", "trang");
      // Hai bài cuối cùng giờ: mã lớn đứng trước.
      post.createdAt = base.plusNanos(Math.min(i, 3) * 1_000L);
      expected.add(post.id);
    }
    reread();
    refresh("posts");
    var order =
        COMMUNITY.posts.values().stream()
            .sorted(
                (a, b) ->
                    a.createdAt.equals(b.createdAt)
                        ? b.id.toString().compareTo(a.id.toString())
                        : b.createdAt.compareTo(a.createdAt))
            .map(it -> it.id)
            .toList();

    var request = searchRequest(UUID.randomUUID(), "trang");
    request.put("size", 2);
    var seen = new ArrayList<UUID>();
    while (true) {
      JsonNode items = ok("search/posts", request).path("items");
      if (items.isEmpty()) {
        break;
      }
      for (JsonNode item : items) {
        var id = UUID.fromString(item.path("id").asString());
        assertThat(Instant.parse(item.path("createdAt").asString()))
            .isEqualTo(COMMUNITY.posts.get(id).createdAt);
        seen.add(id);
      }
      var last = items.get(items.size() - 1);
      request.put(
          "after",
          Map.of("createdAt", last.path("createdAt").asString(), "id", last.path("id").asString()));
    }

    assertThat(seen).isEqualTo(order).hasSize(5);
  }

  @Test
  void badRequestsAndWrongCallersAreRefused() {
    var request = searchRequest(UUID.randomUUID(), "a");
    assertThat(call("search/posts", null, request).statusCode()).isEqualTo(401);
    assertThat(call("search/posts", TestKeys.token("posts.index.read"), request).statusCode())
        .isEqualTo(403);
    var none = searchRequest(UUID.randomUUID());
    assertThat(call("search/posts", TestKeys.token(SEARCH_SCOPE), none).statusCode())
        .isEqualTo(400);
    request.put("size", 101);
    var response = call("search/posts", TestKeys.token(SEARCH_SCOPE), request);
    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("VALIDATION_FAILED");
  }
}
