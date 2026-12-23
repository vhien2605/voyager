package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.GenericContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** TC-007, TC-008, TC-009 của M16 và phần ghi outbox của FR-013. */
class FriendshipIntegrationTest extends ApiTestSupport {
  private static final int ROUNDS = 50;

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4.11-alpine").withExposedPorts(6379);

  static {
    REDIS.start();
  }

  @Autowired JdbcTemplate jdbc;
  @Autowired JsonMapper json;

  private Member an;
  private Member binh;

  private record Member(UUID id, String token) {}

  @BeforeEach
  void members() {
    an = member();
    binh = member();
    jdbc.update("delete from outbox_events");
  }

  @Test
  void anInvitationIsSeenFromBothSidesAndRepeatingItChangesNothing() {
    assertThat(relationshipIn(invite(an, binh))).isEqualTo("OUTGOING");
    assertThat(relationshipIn(invite(an, binh))).isEqualTo("OUTGOING");

    assertThat(relationship(an, binh)).isEqualTo("OUTGOING");
    assertThat(relationship(binh, an)).isEqualTo("INCOMING");
    assertThat(events()).containsExactly("social.friend.requested");
    assertThat(sent(an)).isEqualTo(1);
    assertThat(follows(an, binh)).isZero();
  }

  @Test
  void acceptingMakesFriendsWhoFollowEachOther() {
    invite(an, binh);

    var accepted = accept(binh, an);

    assertThat(accepted.statusCode()).isEqualTo(200);
    assertThat(relationshipIn(accepted)).isEqualTo("FRIENDS");
    assertThat(relationship(an, binh)).isEqualTo("FRIENDS");
    assertThat(relationship(binh, an)).isEqualTo("FRIENDS");
    assertThat(follows(an, binh)).isEqualTo(2);
    assertThat(read(view(an, binh)).get("following").asBoolean()).isTrue();
    assertThat(events()).containsExactly("social.friend.requested", "social.friend.accepted");
    assertThat(relationshipIn(invite(an, binh))).as("mời khi đã là bạn").isEqualTo("FRIENDS");
    assertThat(events()).hasSize(2);
  }

  @Test
  void invitingSomeoneWhoAlreadyInvitedMeAcceptsAndIsFree() {
    invite(an, binh);

    assertThat(relationshipIn(invite(binh, an))).isEqualTo("FRIENDS");

    assertThat(sent(binh)).isZero();
    assertThat(events()).containsExactly("social.friend.requested", "social.friend.accepted");
  }

  @Test
  void cancellingAndDecliningBothRemoveTheInvitationQuietly() {
    for (var closer : List.of(an, binh)) {
      invite(an, binh);
      Member other = closer == an ? binh : an;

      assertThat(remove(closer, other).statusCode()).isEqualTo(204);
      assertThat(remove(closer, other).statusCode()).as("lặp lại").isEqualTo(204);

      assertThat(relationship(an, binh)).isEqualTo("NONE");
      assertThat(accept(binh, an).body()).contains("REQUEST_GONE");
    }
    assertThat(events())
        .containsExactly(
            "social.friend.requested", "social.friend.request-closed",
            "social.friend.requested", "social.friend.request-closed");
    assertThat(sent(an)).as("mời lại vẫn tính").isEqualTo(2);
  }

  @Test
  void invitingAgainIsANewInvitation() {
    invite(an, binh);
    remove(binh, an);
    invite(an, binh);

    assertThat(
            jdbc.queryForList(
                "select distinct payload::json->>'requestId' from outbox_events"
                    + " where type = 'social.friend.requested'"))
        .hasSize(2);
  }

  @Test
  void theSenderCannotAcceptTheirOwnInvitation() {
    invite(an, binh);

    var response = accept(an, binh);

    assertThat(response.statusCode()).isEqualTo(404);
    assertThat(response.body()).contains("REQUEST_GONE");
    assertThat(relationship(an, binh)).isEqualTo("OUTGOING");
  }

  @Test
  void unfriendingRemovesBothFollowsAndDecliningDoesNotUnfriend() {
    invite(an, binh);
    accept(binh, an);
    remove(an, binh); // không còn lời mời nào, không được đụng tới bạn bè
    assertThat(relationship(an, binh)).isEqualTo("FRIENDS");

    assertThat(unfriend(binh, an).statusCode()).isEqualTo(204);
    assertThat(unfriend(binh, an).statusCode()).as("lặp lại").isEqualTo(204);

    assertThat(relationship(an, binh)).isEqualTo("NONE");
    assertThat(relationship(binh, an)).isEqualTo("NONE");
    assertThat(follows(an, binh)).isZero();
    assertThat(events())
        .containsExactly(
            "social.friend.requested", "social.friend.accepted", "social.friend.removed");
  }

  @Test
  void unfriendingAStrangerKeepsTheFollowAndTheInvitation() {
    invite(an, binh);
    jdbc.update(
        "insert into user_follows (follower_id, followee_id, created_at) values (?, ?, now())",
        an.id(), binh.id());

    assertThat(unfriend(an, binh).statusCode()).isEqualTo(204);

    assertThat(follows(an, binh)).isEqualTo(1);
    assertThat(relationship(an, binh)).isEqualTo("OUTGOING");
  }

  @Test
  void refusesMyselfAStrangerWhoDoesNotExistAndALockedAccount() {
    assertThat(invite(an, an).statusCode()).isEqualTo(400);
    assertThat(invite(an, new Member(UUID.randomUUID(), null)).statusCode()).isEqualTo(404);
    assertThat(
            send("POST", "/api/users/me/friend-requests", an.token(), "{}").statusCode())
        .isEqualTo(400);

    invite(an, binh);
    jdbc.update("update users set locked = true where user_id = ?", an.id());
    assertThat(accept(binh, an).body()).contains("REQUEST_GONE");
    assertThat(invite(binh, an).statusCode()).isEqualTo(404);
    jdbc.update("update users set locked = false where user_id = ?", an.id());
    assertThat(accept(binh, an).statusCode()).isEqualTo(200);
  }

  @Test
  void friendsSeeAFriendsOnlyProfileAndNobodyElseDoes() {
    send("PUT", "/api/users/me/visibility", an.token(), "{\"visibility\":\"FRIENDS\"}");
    invite(binh, an);
    assertThat(read(view(binh, an)).has("styles")).as("mới mời").isFalse();
    accept(an, binh);

    assertThat(read(view(binh, an)).has("styles")).isTrue();
    assertThat(read(view(member(), an)).has("styles")).isFalse();
  }

  @Test
  void listsInvitationsByDirectionNewestFirstWithoutLockedPeople() {
    var third = member();
    var locked = member();
    invite(binh, an);
    invite(third, an);
    invite(locked, an);
    invite(an, member());
    jdbc.update("update users set locked = true where user_id = ?", locked.id());

    JsonNode incoming = requests(an, "INCOMING&size=1");
    assertThat(incoming.get("total").asInt()).isEqualTo(2);
    assertThat(incoming.get("items")).hasSize(1);
    assertThat(incoming.get("items").get(0).get("userId").asString())
        .isEqualTo(third.id().toString());
    assertThat(incoming.get("items").get(0).get("relationship").asString()).isEqualTo("INCOMING");
    assertThat(requests(an, "INCOMING&size=1&page=1").get("items").get(0).get("userId").asString())
        .isEqualTo(binh.id().toString());
    assertThat(requests(an, "OUTGOING").get("total").asInt()).isEqualTo(1);
    for (String bad : List.of("", "?direction=x", "?direction=INCOMING&size=21",
        "?direction=INCOMING&page=-1")) {
      assertThat(call("GET", "/api/users/me/friend-requests" + bad, an.token()).statusCode())
          .isEqualTo(400);
    }
  }

  @Test
  void theThirtyFirstInvitationInADayWaitsForTheOldestToAge() {
    Instant oldest = Instant.now().minus(Duration.ofHours(23));
    alreadySent(an, 30, oldest);

    var refused = invite(an, binh);

    assertThat(refused.statusCode()).isEqualTo(429);
    assertThat(refused.body()).contains("FRIEND_REQUEST_LIMIT");
    assertThat(Instant.parse(json.readTree(refused.body()).get("retryAt").asString()))
        .isBetween(oldest.plusSeconds(86_399), oldest.plusSeconds(86_401));
    assertThat(relationship(an, binh)).isEqualTo("NONE");
    invite(binh, an);
    assertThat(relationshipIn(invite(an, binh))).as("mời chéo không tính").isEqualTo("FRIENDS");
  }

  @Test
  void invitationsOlderThanADayDoNotCount() {
    alreadySent(an, 30, Instant.now().minus(Duration.ofHours(25)));

    assertThat(invite(an, binh).statusCode()).isEqualTo(200);
  }

  @Test
  void onlyOneOfFiveSimultaneousInvitationsFitsTheLastSlot() throws Exception {
    var others = List.of(member(), member(), member(), member(), member());
    for (int round = 0; round < ROUNDS; round++) {
      jdbc.update("delete from friendships");
      jdbc.update("delete from friend_request_log");
      alreadySent(an, 29, Instant.now().minusSeconds(60));

      var answers =
          together(others.stream().map(other -> task(() -> invite(an, other))).toList());

      assertThat(answers)
          .extracting(HttpResponse::statusCode)
          .containsExactlyInAnyOrder(200, 429, 429, 429, 429);
      assertThat(sent(an)).isEqualTo(30);
    }
  }

  @Test
  void crossingInvitationsAlwaysEndAsOneFriendship() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      jdbc.update("delete from outbox_events");

      var answers = together(List.of(task(() -> invite(an, binh)), task(() -> invite(binh, an))));

      assertThat(answers).extracting(HttpResponse::statusCode).containsOnly(200);
      assertThat(relationship(an, binh)).isEqualTo("FRIENDS");
      assertThat(follows(an, binh)).isEqualTo(2);
      assertThat(events())
          .containsExactly("social.friend.requested", "social.friend.accepted");
      unfriend(an, binh);
      jdbc.update("delete from friend_request_log");
    }
  }

  @Test
  void aRingOfInvitationsNeverDeadlocks() throws Exception {
    var chi = member();
    for (int round = 0; round < ROUNDS; round++) {
      var answers =
          together(
              List.of(
                  task(() -> invite(an, binh)),
                  task(() -> invite(binh, chi)),
                  task(() -> invite(chi, an))));

      assertThat(answers).extracting(HttpResponse::statusCode).containsOnly(200);
      jdbc.update("delete from friendships");
      jdbc.update("delete from friend_request_log");
    }
  }

  @Test
  void acceptingWhileTheSenderCancelsHasExactlyOneOutcome() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      jdbc.update("delete from friend_request_log");
      invite(an, binh);

      var answers = together(List.of(task(() -> remove(an, binh)), task(() -> accept(binh, an))));

      assertThat(answers.getFirst().statusCode()).isEqualTo(204);
      boolean friends = answers.getLast().statusCode() == 200;
      assertThat(answers.getLast().statusCode()).isIn(200, 404);
      assertThat(relationship(an, binh)).isEqualTo(friends ? "FRIENDS" : "NONE");
      assertThat(follows(an, binh)).isEqualTo(friends ? 2 : 0);
      unfriend(an, binh);
    }
  }

  private static Callable<HttpResponse<String>> task(Callable<HttpResponse<String>> task) {
    return task;
  }

  private Member member() {
    UUID id = UUID.randomUUID();
    var member = new Member(id, token(id, KEY, List.of("USER"), 300));
    call("GET", "/api/users/me", member.token());
    return member;
  }

  private HttpResponse<String> invite(Member from, Member to) {
    return send(
        "POST",
        "/api/users/me/friend-requests",
        from.token(),
        "{\"userId\":\"" + to.id() + "\"}");
  }

  private HttpResponse<String> accept(Member me, Member sender) {
    return call(
        "POST", "/api/users/me/friend-requests/" + sender.id() + "/accept", me.token());
  }

  private HttpResponse<String> remove(Member me, Member other) {
    return call("DELETE", "/api/users/me/friend-requests/" + other.id(), me.token());
  }

  private HttpResponse<String> unfriend(Member me, Member other) {
    return call("DELETE", "/api/users/me/friends/" + other.id(), me.token());
  }

  private HttpResponse<String> view(Member viewer, Member target) {
    return call("GET", "/api/users/" + target.id(), viewer.token());
  }

  private JsonNode requests(Member me, String query) {
    return read(call("GET", "/api/users/me/friend-requests?direction=" + query, me.token()));
  }

  private String relationship(Member viewer, Member target) {
    return relationshipIn(view(viewer, target));
  }

  private String relationshipIn(HttpResponse<String> response) {
    return read(response).get("relationship").asString();
  }

  private JsonNode read(HttpResponse<String> response) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return json.readTree(response.body());
  }

  private List<String> events() {
    return new ArrayList<>(
        jdbc.queryForList(
            "select type from outbox_events where type like 'social.%' order by created_at",
            String.class));
  }

  private int sent(Member member) {
    return jdbc.queryForObject(
        "select count(*) from friend_request_log where sender_id = ?", Integer.class, member.id());
  }

  private int follows(Member one, Member two) {
    return jdbc.queryForObject(
        "select count(*) from user_follows"
            + " where follower_id in (?, ?) and followee_id in (?, ?)",
        Integer.class,
        one.id(), two.id(), one.id(), two.id());
  }

  private void alreadySent(Member member, int count, Instant at) {
    jdbc.update(
        "insert into friend_request_log (sender_id, sent_at)"
            + " select ?, ?::timestamptz from generate_series(1, ?)",
        member.id(), at.toString(), count);
  }
}
