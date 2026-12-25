package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import vt.voyager.community_service.domain.value.PostVisibility;

/** TC-018: danh sách người bày tỏ. */
class ReactionPeopleIntegrationTest extends ReactionTestSupport {
  private static final String[] KINDS = {"LIKE", "LOVE", "HAHA", "WOW", "SAD", "ANGRY"};

  private List<Member> reacted(UUID post, int count) {
    return IntStream.range(0, count)
        .mapToObj(
            i -> {
              var person = named("Người " + i);
              assertThat(react(person, post, KINDS[i % 6]).statusCode()).isEqualTo(200);
              return person;
            })
        .toList();
  }

  private static List<String> ids(JsonNode page) {
    var ids = new ArrayList<String>();
    page.path("items").forEach(it -> ids.add(it.path("person").path("userId").asString()));
    return ids;
  }

  /** Kéo hết các trang; {@code between} chạy sau trang đầu. */
  private List<String> all(Member me, UUID post, String query, Runnable between) {
    var ids = new ArrayList<String>();
    String cursor = null;
    do {
      var response =
          reactors(me, post, "?" + query + (cursor == null ? "" : "&cursor=" + cursor));
      assertThat(response.statusCode()).isEqualTo(200);
      var page = body(response);
      ids.addAll(ids(page));
      if (cursor == null) {
        between.run();
      }
      cursor = page.path("nextCursor").isNull() ? null : page.path("nextCursor").asString();
    } while (cursor != null);
    return ids;
  }

  private static List<String> newestFirst(List<Member> people) {
    return people.reversed().stream().map(it -> it.id().toString()).toList();
  }

  @Test
  void everyoneButTheBlockedAndTheLockedOnceNewestFirstWithTrueNumbers() {
    var a = named("An");
    var me = named("Tôi");
    var post = stored(a, PostVisibility.PUBLIC);
    var people = reacted(post, 60);
    USERS.block(me.id(), people.get(3).id());
    USERS.block(people.get(30).id(), me.id());
    USERS.lock(people.get(45).id());
    var shown = new ArrayList<>(people);
    shown.removeAll(List.of(people.get(3), people.get(30), people.get(45)));
    var expected = newestFirst(shown);

    var first = body(reactors(me, post, ""));
    assertThat(first.propertyNames())
        .containsExactlyInAnyOrder("total", "counts", "items", "nextCursor");
    assertThat(first.path("total").asInt()).isEqualTo(60);
    assertThat(first.path("counts").path("LIKE").asInt()).isEqualTo(10);
    assertThat(first.path("items").size()).isEqualTo(20);
    var item = first.path("items").get(0);
    assertThat(item.propertyNames()).containsExactlyInAnyOrder("person", "kind");
    assertThat(item.path("kind").asString()).isEqualTo(KINDS[59 % 6]);
    assertThat(item.path("person").path("displayName").asString()).isEqualTo("Người 59");
    assertThat(item.path("person").path("avatar").path("url128").asString()).isEqualTo("/a/128");

    assertThat(all(me, post, "size=50", () -> {})).containsExactlyElementsOf(expected);
    // Có người bày tỏ thêm giữa chừng: không trùng, không sót người cũ.
    assertThat(all(me, post, "size=1", () -> reacted(post, 2)))
        .containsExactlyElementsOf(expected);
    var later = body(reactors(me, post, "?size=50"));
    assertThat(later.path("total").asInt()).isEqualTo(62);

    for (int k = 0; k < 6; k++) {
      var kind = KINDS[k];
      var of = new ArrayList<Member>();
      for (int i = k; i < 60; i += 6) {
        if (shown.contains(people.get(i))) {
          of.add(people.get(i));
        }
      }
      var found = all(me, post, "size=4&kind=" + kind, () -> {});
      assertThat(found).as(kind).containsSubsequence(newestFirst(of));
      assertThat(body(reactors(me, post, "?kind=" + kind)).path("total").asInt()).isEqualTo(62);
    }
  }

  @Test
  void aLongRunOfLockedPeopleIsReadOver() {
    var a = named("An");
    var post = stored(a, PostVisibility.PUBLIC);
    var people = reacted(post, 12);
    people.subList(2, 12).forEach(it -> USERS.lock(it.id()));

    var page = body(reactors(a, post, "?size=5"));

    assertThat(ids(page)).containsExactlyElementsOf(newestFirst(people.subList(0, 2)));
    assertThat(page.path("nextCursor").isNull()).isTrue();
  }

  @Test
  void badSizeKindAndCursorAre400AndAHiddenPostIs404() {
    var a = named("An");
    var post = stored(a, PostVisibility.ONLY_ME);

    for (var query :
        List.of("?size=51", "?size=0", "?kind=BOO", "?cursor=abc", "?cursor=%21%21")) {
      var refused = reactors(a, post, query);
      assertThat(refused.statusCode()).as(query).isEqualTo(400);
      assertThat(code(refused)).isEqualTo("VALIDATION_FAILED");
    }
    var hidden = reactors(named("Lạ"), post, "?size=51");
    assertThat(code(hidden)).isEqualTo("POST_UNAVAILABLE");
    assertThat(reactors(a, post, "?size=50").statusCode()).isEqualTo(200);
  }

  @Test
  void namesThatCannotBeAskedAre503AndAModeratorInABlockReadsTheList() {
    var a = named("An");
    var post = stored(a, PostVisibility.PUBLIC);
    reacted(post, 2);
    var moderator = moderator();
    USERS.block(a.id(), moderator.id());

    assertThat(body(reactors(moderator, post, "")).path("items").size()).isEqualTo(2);
    var me = named("Tôi");
    reacted(post, 1);
    USERS.summariesDown = true;
    assertThat(reactors(me, post, "").statusCode()).isEqualTo(503);
  }
}
