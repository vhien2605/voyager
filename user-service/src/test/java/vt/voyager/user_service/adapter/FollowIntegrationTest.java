package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

/** TC-010, TC-011, TC-012 của M16. */
class FollowIntegrationTest extends SocialTestSupport {
  private static final int ROUNDS = 50;

  private Member an;
  private Member binh;

  @BeforeEach
  void members() {
    an = member();
    binh = member();
    jdbc.update("delete from outbox_events");
  }

  @Test
  void followingAnOpenProfileIsOneWayAndRepeatable() {
    assertThat(follow(an, binh).statusCode()).isEqualTo(200);
    assertThat(follow(an, binh).statusCode()).as("lặp lại").isEqualTo(200);

    assertThat(read(view(an, binh)).get("following").asBoolean()).isTrue();
    assertThat(read(view(binh, an)).get("following").asBoolean()).isFalse();
    assertThat(relationship(an, binh)).isEqualTo("NONE");
    assertThat(events()).containsExactly("social.user.followed");

    assertThat(unfollow(an, binh).statusCode()).isEqualTo(204);
    assertThat(unfollow(an, binh).statusCode()).as("lặp lại").isEqualTo(204);
    assertThat(follows(an, binh)).isZero();
    assertThat(events()).hasSize(1);
  }

  @Test
  void aClosedProfileCanBeFollowedByFriendsOnlyAndOnlyWhileItAllowsFriends() {
    befriend(an, binh);
    unfollow(an, binh);
    var stranger = member();

    visibility(binh, "FRIENDS");
    assertThat(follow(stranger, binh).statusCode()).isEqualTo(403);
    assertThat(follow(stranger, binh).body()).contains("NOT_FOLLOWABLE");
    assertThat(follow(an, binh).statusCode()).isEqualTo(200);

    unfollow(an, binh);
    visibility(binh, "ONLY_ME");
    assertThat(follow(an, binh).statusCode()).isEqualTo(403);
  }

  @Test
  void refusesMyselfAMissingPersonAndALockedOne() {
    assertThat(follow(an, an).statusCode()).isEqualTo(400);
    assertThat(unfollow(an, an).statusCode()).isEqualTo(400);
    assertThat(unfollow(an, new Member(UUID.randomUUID(), null)).statusCode()).isEqualTo(204);
    assertThat(follow(an, new Member(UUID.randomUUID(), null)).statusCode()).isEqualTo(404);
    lockAccount(binh, true);
    assertThat(follow(an, binh).statusCode()).isEqualTo(404);
    lockAccount(binh, false);
  }

  @Test
  void closingTheProfileDropsFollowersWhoAreNotFriends() {
    for (String level : List.of("FRIENDS", "ONLY_ME")) {
      var owner = member();
      var friend = member();
      var stranger = member();
      befriend(owner, friend);
      follow(stranger, owner);
      follow(owner, stranger);

      visibility(owner, level);

      assertThat(follows(stranger, owner)).as("chỉ còn chiều chủ hồ sơ theo dõi").isEqualTo(1);
      assertThat(read(view(owner, stranger)).get("following").asBoolean()).isTrue();
      assertThat(follows(friend, owner)).isEqualTo(2);
    }
  }

  @Test
  void aDoubleClickMakesOneFollowAndOneEvent() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      jdbc.update("delete from outbox_events");

      var answers = together(List.of(task(() -> follow(an, binh)), task(() -> follow(an, binh))));

      assertThat(answers).extracting(HttpResponse::statusCode).containsOnly(200);
      assertThat(follows(an, binh)).isEqualTo(1);
      assertThat(events()).containsExactly("social.user.followed");
      unfollow(an, binh);
    }
  }

  @Test
  void nobodySlipsInWhileTheProfileIsClosing() throws Exception {
    befriend(an, binh);
    var strangers = IntStream.range(0, 50).mapToObj(i -> member()).toList();
    for (int round = 0; round < ROUNDS; round++) {
      visibility(binh, "MEMBERS");
      var tasks = new ArrayList<Callable<HttpResponse<String>>>();
      strangers.forEach(stranger -> tasks.add(() -> follow(stranger, binh)));
      tasks.add(25, () -> visibility(binh, "ONLY_ME"));

      var answers = together(tasks);

      assertThat(answers).extracting(HttpResponse::statusCode).allMatch(it -> it == 200 || it == 403);
      assertThat(
              jdbc.queryForList(
                  "select follower_id from user_follows where followee_id = ?",
                  UUID.class,
                  binh.id()))
          .containsExactly(an.id());
    }
  }

  @Test
  void acceptingWhileTheProfileClosesKeepsBothFollows() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      visibility(binh, "MEMBERS");
      follow(an, binh);
      jdbc.update("delete from friend_request_log");
      invite(an, binh);

      var answers =
          together(List.of(task(() -> accept(binh, an)), task(() -> visibility(binh, "FRIENDS"))));

      assertThat(answers).extracting(HttpResponse::statusCode).containsOnly(200);
      assertThat(follows(an, binh)).isEqualTo(2);
      unfriend(an, binh);
    }
  }

  @Test
  void listsFriendsInPagesNewestFirstWithoutLockedPeople() {
    var friends = IntStream.range(0, 44).mapToObj(i -> member()).toList();
    friends.forEach(
        friend -> {
          jdbc.update("delete from friend_request_log");
          befriend(binh, friend);
        });
    lockAccount(friends.get(10), true);

    var seen = new ArrayList<String>();
    for (int page = 0; page < 3; page++) {
      JsonNode answer = read(list(an, binh, "friends?page=" + page));
      assertThat(answer.get("total").asInt()).isEqualTo(43);
      assertThat(answer.get("items")).hasSize(page < 2 ? 20 : 3);
      seen.addAll(ids(answer));
    }

    assertThat(seen).hasSize(43).doesNotHaveDuplicates();
    assertThat(seen.getFirst()).isEqualTo(friends.getLast().id().toString());
    assertThat(seen).doesNotContain(friends.get(10).id().toString());
    assertThat(list(an, binh, "friends?size=21").statusCode()).isEqualTo(400);
    assertThat(list(an, binh, "friends?page=-1").statusCode()).isEqualTo(400);
  }

  @ParameterizedTest
  @ValueSource(strings = {"followers", "following"})
  void pagesFollowersAndFollowingWithoutLockedOrBlockingPeople(String kind) {
    var others = IntStream.range(0, 45).mapToObj(i -> member()).toList();
    others.forEach(
        other ->
            assertThat(
                    (kind.equals("followers") ? follow(other, binh) : follow(binh, other))
                        .statusCode())
                .isEqualTo(200));
    var locked = others.get(10);
    var blocking = others.get(20);
    lockAccount(locked, true);
    assertThat(call("PUT", "/api/users/me/blocks/" + an.id(), blocking.token()).statusCode())
        .isEqualTo(204);

    var seen = new ArrayList<String>();
    for (int page = 0; page < 3; page++) {
      JsonNode answer = read(list(an, binh, kind + "?page=" + page));
      assertThat(answer.get("total").asInt()).isEqualTo(43);
      assertThat(answer.get("items")).hasSize(page < 2 ? 20 : 3);
      seen.addAll(ids(answer));
    }

    assertThat(seen).hasSize(43).doesNotHaveDuplicates();
    assertThat(seen.getFirst()).isEqualTo(others.getLast().id().toString());
    assertThat(seen).doesNotContain(locked.id().toString(), blocking.id().toString());
    assertThat(read(list(binh, binh, kind)).get("total").asInt())
        .as("người chỉ chặn người xem vẫn còn trong danh sách của chủ")
        .isEqualTo(44);
    assertThat(list(an, binh, kind + "?size=21").statusCode()).isEqualTo(400);
  }

  @Test
  void followersAndFollowingAreOppositeDirections() {
    var chi = member();
    follow(an, binh);
    follow(binh, chi);

    assertThat(ids(read(list(chi, binh, "followers")))).containsExactly(an.id().toString());
    assertThat(ids(read(list(an, binh, "following")))).containsExactly(chi.id().toString());
    assertThat(read(list(an, chi, "followers")).get("items").get(0).propertyNames())
        .containsExactlyInAnyOrder("userId", "username", "displayName", "avatar", "relationship");
  }

  @Test
  void listsFollowTheProfileLevel() {
    var stranger = member();
    befriend(an, binh);

    for (String kind : List.of("friends", "followers", "following")) {
      visibility(binh, "FRIENDS");
      assertThat(list(binh, binh, kind).statusCode()).isEqualTo(200);
      assertThat(list(an, binh, kind).statusCode()).isEqualTo(200);
      assertThat(list(stranger, binh, kind).statusCode()).isEqualTo(404);
      visibility(binh, "ONLY_ME");
      assertThat(list(binh, binh, kind).statusCode()).isEqualTo(200);
      assertThat(list(an, binh, kind).statusCode()).isEqualTo(404);
      assertThat(list(an, new Member(UUID.randomUUID(), null), kind).statusCode()).isEqualTo(404);
    }
  }

  private HttpResponse<String> list(Member viewer, Member owner, String kind) {
    return call("GET", "/api/users/" + owner.id() + "/" + kind, viewer.token());
  }

  private static List<String> ids(JsonNode page) {
    return StreamSupport.stream(page.get("items").spliterator(), false)
        .map(item -> item.get("userId").asString())
        .toList();
  }
}
