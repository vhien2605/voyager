package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** TC-013, TC-014 của M16. */
class BlockIntegrationTest extends SocialTestSupport {
  private static final int ROUNDS = 50;

  private Member an;
  private Member binh;

  @BeforeEach
  void members() {
    an = member();
    binh = member();
    jdbc.update("delete from outbox_events");
    jdbc.update("delete from friend_request_log");
  }

  @Test
  void blockingAFriendRemovesEverythingBetweenThem() {
    befriend(an, binh);
    jdbc.update("delete from outbox_events");

    assertThat(block(an, binh).statusCode()).isEqualTo(204);
    assertThat(block(an, binh).statusCode()).as("lặp lại").isEqualTo(204);

    assertOnlyBlocked(1);
    assertThat(events()).containsExactly("social.user.blocked");
  }

  @Test
  void neitherSideFindsTheOtherAnywhere() {
    var chi = member();
    befriend(chi, an);
    befriend(chi, binh);
    follow(an, chi);
    follow(binh, chi);
    block(an, binh);

    for (var pair : List.of(List.of(an, binh), List.of(binh, an))) {
      var viewer = pair.get(0);
      var target = pair.get(1);
      String username = username(target);
      assertThat(view(viewer, target).statusCode()).isEqualTo(404);
      assertThat(call("GET", "/api/users/by-username/" + username, viewer.token()).statusCode())
          .isEqualTo(404);
      var search =
          send("POST", "/api/users/search", viewer.token(), "{\"q\":\"" + username + "\"}");
      assertThat(ids(read(search))).isEmpty();
      for (String kind : List.of("friends", "followers", "following")) {
        assertThat(
                call("GET", "/api/users/" + target.id() + "/" + kind, viewer.token()).statusCode())
            .isEqualTo(404);
      }
      assertThat(invite(viewer, target).statusCode()).isEqualTo(404);
      assertThat(accept(viewer, target).statusCode()).isEqualTo(404);
      assertThat(follow(viewer, target).statusCode()).isEqualTo(404);
      for (String kind : List.of("friends", "followers")) {
        var seen = read(call("GET", "/api/users/" + chi.id() + "/" + kind, viewer.token()));
        assertThat(ids(seen)).containsExactly(viewer.id().toString());
        assertThat(seen.get("total").asInt()).isEqualTo(1);
      }
    }
    assertThat(ids(read(call("GET", "/api/users/" + chi.id() + "/friends", chi.token()))))
        .as("người thứ ba vẫn thấy cả hai")
        .hasSize(2);
  }

  @Test
  void aTwoWayBlockEndsOnlyWhenBothLetGo() {
    block(an, binh);
    assertThat(block(binh, an).statusCode()).as("chặn lại người đang chặn mình").isEqualTo(204);

    assertThat(unblock(an, binh).statusCode()).isEqualTo(204);
    assertThat(view(an, binh).statusCode()).isEqualTo(404);
    assertThat(view(binh, an).statusCode()).isEqualTo(404);
    assertThat(ids(blocked(binh, ""))).containsExactly(an.id().toString());
    assertThat(ids(blocked(an, ""))).isEmpty();

    assertThat(unblock(binh, an).statusCode()).isEqualTo(204);
    assertThat(unblock(binh, an).statusCode()).as("lặp lại").isEqualTo(204);
    assertThat(relationship(an, binh)).isEqualTo("NONE");
    assertThat(invite(an, binh).statusCode()).isEqualTo(200);
  }

  @Test
  void onlyTheBlockerSeesTheListNewestFirst() {
    var chi = member();
    block(an, binh);
    block(an, chi);

    var list = blocked(an, "");

    assertThat(ids(list)).containsExactly(chi.id().toString(), binh.id().toString());
    assertThat(list.get("total").asInt()).isEqualTo(2);
    assertThat(ids(blocked(an, "?page=1&size=1"))).containsExactly(binh.id().toString());
    assertThat(blocked(binh, "").get("total").asInt()).isZero();
    assertThat(call("GET", "/api/users/me/blocks?size=21", an.token()).statusCode()).isEqualTo(400);
    assertThat(call("GET", "/api/users/me/blocks", null).statusCode()).isEqualTo(401);
  }

  @Test
  void someoneWhoBlocksMeBackShowsNothingButTheId() {
    String oldName = rename(an);
    String oldUsername = username(an);
    block(an, binh);
    block(binh, an);
    String newName = rename(an);
    send(
        "PUT",
        "/api/users/me/username",
        an.token(),
        "{\"username\":\"moi" + an.id().toString().substring(0, 8) + "\"}");
    String newUsername = username(an);
    assertThat(newUsername).isNotEqualTo(oldUsername);
    String avatar = "https://cdn.example/" + an.id();
    jdbc.update(
        "insert into user_avatars (user_id, request_seq, status, url512, url128)"
            + " values (?, 1, 'READY', ?, ?)",
        an.id(),
        avatar + "/512",
        avatar + "/128");

    for (var pair : List.of(List.of(binh, an), List.of(an, binh))) {
      var response = call("GET", "/api/users/me/blocks", pair.get(0).token());
      var list = read(response);
      assertThat(ids(list)).containsExactly(pair.get(1).id().toString());
      assertThat(list.get("total").asInt()).isEqualTo(1);
      var row = list.get("items").get(0);
      assertThat(row.get("username").isNull()).as(response.body()).isTrue();
      assertThat(row.get("displayName").isNull()).isTrue();
      assertThat(row.get("avatar").get("url512").isNull()).isTrue();
      assertThat(row.get("avatar").get("url128").isNull()).isTrue();
    }
    assertThat(call("GET", "/api/users/me/blocks", binh.token()).body())
        .doesNotContain(oldName, newName, oldUsername, newUsername, avatar);

    unblock(an, binh);

    var row = blocked(binh, "").get("items").get(0);
    assertThat(row.get("displayName").asString()).isEqualTo(newName);
    assertThat(row.get("username").asString()).isEqualToIgnoringCase(newUsername);
    assertThat(row.get("avatar").get("url128").asString()).isEqualTo(avatar + "/128");
  }

  @Test
  void aOneWayBlockStillShowsWhoWasBlocked() {
    String name = rename(binh);
    block(an, binh);

    var row = blocked(an, "").get("items").get(0);

    assertThat(row.get("displayName").asString()).isEqualTo(name);
    assertThat(row.get("username").asString()).isEqualToIgnoringCase(username(binh));
  }

  private String rename(Member member) {
    String name = "Ten " + UUID.randomUUID();
    long version =
        read(call("GET", "/api/users/me", member.token())).get("version").asLong();
    var response =
        send(
            "PUT",
            "/api/users/me",
            member.token(),
            "{\"displayName\":\"%s\",\"language\":\"vi\",\"currency\":\"VND\",\"version\":%d}"
                .formatted(name, version));
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return name;
  }

  @Test
  void refusesMyself() {
    assertThat(block(an, an).statusCode()).isEqualTo(400);
    assertThat(unblock(an, an).statusCode()).isEqualTo(400);
  }

  /** B-2: cùng câu trả lời như khi chặn người đang chặn mình, nên không dò được ai là ai. */
  @Test
  void blockingAMissingOrLockedPersonLooksDoneButWritesNothing() {
    var nobody = new Member(UUID.randomUUID(), null);
    lockAccount(binh, true);

    assertThat(block(an, nobody).statusCode()).isEqualTo(204);
    assertThat(block(an, binh).statusCode()).isEqualTo(204);
    assertThat(unblock(an, nobody).statusCode()).isEqualTo(204);

    lockAccount(binh, false);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from user_blocks where blocker_id = ?", Integer.class, an.id()))
        .isZero();
    assertThat(events()).isEmpty();
  }

  @Test
  void blockingWinsOverAccepting() throws Exception {
    race(() -> invite(an, binh), () -> accept(binh, an), 1);
  }

  @Test
  void blockingWinsOverInviting() throws Exception {
    race(() -> {}, () -> invite(binh, an), 1);
  }

  @Test
  void blockingWinsOverACrossedInvitation() throws Exception {
    race(() -> invite(an, binh), () -> invite(binh, an), 1);
  }

  @Test
  void blockingWinsOverFollowing() throws Exception {
    race(() -> {}, () -> follow(binh, an), 1);
  }

  @Test
  void bothCanBlockAtTheSameTime() throws Exception {
    race(() -> befriend(an, binh), () -> block(binh, an), 2);
  }

  private interface Call {
    HttpResponse<String> send();
  }

  private void race(Runnable before, Call other, int blocks) throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      jdbc.update("delete from friend_request_log");
      before.run();

      var answers = together(List.of(task(() -> block(an, binh)), task(other::send)));

      assertThat(answers.getFirst().statusCode()).isEqualTo(204);
      assertThat(answers).extracting(HttpResponse::statusCode).allMatch(it -> it < 500);
      assertOnlyBlocked(blocks);
      unblock(an, binh);
      unblock(binh, an);
    }
  }

  private void assertOnlyBlocked(int blocks) {
    assertThat(between("user_blocks", "blocker_id", "blocked_id")).isEqualTo(blocks);
    assertThat(between("friendships", "user_low", "user_high")).isZero();
    assertThat(follows(an, binh)).isZero();
  }

  private int between(String table, String one, String other) {
    return jdbc.queryForObject(
        "select count(*) from %s where (%s = ? and %s = ?) or (%s = ? and %s = ?)"
            .formatted(table, one, other, one, other),
        Integer.class,
        an.id(),
        binh.id(),
        binh.id(),
        an.id());
  }

  private String username(Member member) {
    return jdbc.queryForObject(
        "select username_key from usernames where user_id = ? and held_until is null",
        String.class,
        member.id());
  }

  private HttpResponse<String> block(Member me, Member other) {
    return call("PUT", "/api/users/me/blocks/" + other.id(), me.token());
  }

  private HttpResponse<String> unblock(Member me, Member other) {
    return call("DELETE", "/api/users/me/blocks/" + other.id(), me.token());
  }

  private JsonNode blocked(Member me, String query) {
    return read(call("GET", "/api/users/me/blocks" + query, me.token()));
  }

  private static List<String> ids(JsonNode page) {
    return StreamSupport.stream(page.get("items").spliterator(), false)
        .map(item -> item.get("userId").asString())
        .toList();
  }
}
