package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vt.voyager.user_service.adapter.inbound.scheduler.FriendRequestLogCleanupJob;

/** TC-023 và phần user-service của TC-018 (M16). */
class InternalApiIntegrationTest extends SocialTestSupport {
  private static final List<Boolean> ALLOWED = List.of(true, false);
  private static final List<Boolean> REFUSED = List.of(false, false);
  private final String service = serviceToken("social.internal.read");
  @Autowired FriendRequestLogCleanupJob cleanup;

  @Test
  void onlyTheRightScopeGetsIn() {
    var an = member();
    for (String path :
        List.of(
            "/internal/users/summaries?ids=" + an.id(),
            friendIds(an),
            messageable(an, an.id().toString()))) {
      assertThat(call("GET", path, null).statusCode()).isEqualTo(401);
      assertThat(call("GET", path, an.token()).statusCode()).isEqualTo(403);
      assertThat(call("GET", path, serviceToken("profile.ai.read")).statusCode()).isEqualTo(403);
      assertThat(call("GET", path, service).statusCode()).isEqualTo(200);
    }
    assertThat(call("GET", "/api/users/me", service).statusCode()).isEqualTo(403);
  }

  @Test
  void summariesSkipLockedPeopleAndCarryNoPrivateField() {
    var an = member();
    var locked = member();
    lockAccount(locked, true);

    var found = read(summaries(Stream.of(an.id(), locked.id(), UUID.randomUUID())));

    assertThat(found).hasSize(1);
    assertThat(found.get(0).propertyNames())
        .containsExactlyInAnyOrder("userId", "username", "displayName", "avatar");
    assertThat(found.get(0).get("userId").asString()).isEqualTo(an.id().toString());
    lockAccount(locked, false);
  }

  @Test
  void summariesTakeAtMostOneHundredIds() {
    assertThat(read(summaries(Stream.empty()))).isEmpty();
    assertThat(summaries(ids(100)).statusCode()).isEqualTo(200);
    assertThat(summaries(ids(101)).statusCode()).isEqualTo(400);
  }

  @Test
  void friendIdsAreAcceptedFriendsOnly() {
    var an = member();
    var binh = member();
    var chi = member();
    var locked = member();
    befriend(an, binh);
    befriend(locked, an);
    invite(an, chi);
    lockAccount(locked, true);

    var found = read(call("GET", friendIds(an), service));

    assertThat(found).hasSize(1);
    assertThat(found.get(0).asString()).isEqualTo(binh.id().toString());
    lockAccount(locked, false);
  }

  @Test
  void onlyFriendsAreMessageableBothWays() {
    var an = member();
    var friend = member();
    var invited = member();
    var stranger = member();
    var unknown = UUID.randomUUID();
    befriend(an, friend);
    invite(an, invited);

    var found = answers(an, friend.id(), invited.id(), stranger.id(), unknown, an.id());

    assertThat(found)
        .containsOnly(
            Map.entry(friend.id(), ALLOWED),
            Map.entry(invited.id(), REFUSED),
            Map.entry(stranger.id(), REFUSED),
            Map.entry(unknown, REFUSED),
            Map.entry(an.id(), REFUSED));
    assertThat(answers(friend, an.id())).containsOnly(Map.entry(an.id(), ALLOWED));
    assertThat(answers(invited, an.id())).containsOnly(Map.entry(an.id(), REFUSED));

    unfriend(friend, an);

    assertThat(answers(an, friend.id())).containsOnly(Map.entry(friend.id(), REFUSED));
    assertThat(answers(friend, an.id())).containsOnly(Map.entry(an.id(), REFUSED));
  }

  @Test
  void onlyTheOneWhoBlockedIsToldAboutTheBlock() {
    var an = member();
    var binh = member();
    befriend(an, binh);

    assertThat(call("PUT", "/api/users/me/blocks/" + binh.id(), an.token()).statusCode())
        .isEqualTo(204);

    assertThat(answers(an, binh.id()))
        .containsOnly(Map.entry(binh.id(), List.of(false, true)));
    assertThat(answers(binh, an.id())).containsOnly(Map.entry(an.id(), REFUSED));
  }

  @Test
  void aLockedAccountOnEitherSideIsNotMessageable() {
    var an = member();
    var binh = member();
    befriend(an, binh);
    for (Member locked : List.of(an, binh)) {
      lockAccount(locked, true);

      assertThat(answers(an, binh.id())).containsOnly(Map.entry(binh.id(), REFUSED));
      assertThat(answers(binh, an.id())).containsOnly(Map.entry(an.id(), REFUSED));

      lockAccount(locked, false);
      assertThat(answers(an, binh.id())).containsOnly(Map.entry(binh.id(), ALLOWED));
    }
  }

  @Test
  void messageableTakesOneToOneHundredIdsAndAnswersOncePerId() {
    var an = member();
    var friend = member();
    befriend(an, friend);
    var hundred =
        Stream.concat(Stream.of(friend.id()), ids(99))
            .map(UUID::toString)
            .collect(Collectors.joining(","));
    call("GET", messageable(an, hundred), service);

    long start = System.nanoTime();
    var response = call("GET", messageable(an, hundred), service);
    System.out.println(
        "messageable 100 id: " + (System.nanoTime() - start) / 1_000_000 + " ms");

    assertThat(read(response)).hasSize(100);
    assertThat(read(call("GET", messageable(an, hundred + "," + UUID.randomUUID()), service), 400))
        .isEqualTo("VALIDATION_FAILED");
    assertThat(call("GET", messageable(an, "khong-phai-uuid"), service).statusCode())
        .isEqualTo(400);
    assertThat(read(call("GET", messageable(an, friend.id() + "," + friend.id()), service)))
        .hasSize(1);
  }

  @Test
  void anEmptyElementInTheIdListIsRejectedNotAServerError() {
    var an = member();
    for (String path : List.of("/internal/users/summaries?ids=", messageable(an, ""))) {
      for (String ids : List.of(",", an.id() + ",")) {
        assertThat(read(call("GET", path + ids, service), 400))
            .as(path + ids)
            .isEqualTo("VALIDATION_FAILED");
      }
      assertThat(read(call("GET", path, service))).as(path).isEmpty();
    }
  }

  @Test
  void theInvitationLogIsKeptForTwoDays() {
    var an = member();
    jdbc.update("delete from friend_request_log");
    for (int hours : List.of(47, 49)) {
      jdbc.update(
          "insert into friend_request_log values (?, now() - make_interval(hours => ?))",
          an.id(),
          hours);
    }

    cleanup.run();

    assertThat(sent(an)).isEqualTo(1);
  }

  private static String friendIds(Member member) {
    return "/internal/social/users/" + member.id() + "/friend-ids";
  }

  private static String messageable(Member member, String ids) {
    return "/internal/social/users/" + member.id() + "/messageable?ids=" + ids;
  }

  /** userId tới [allowed, blockedByMe]. */
  private Map<UUID, List<Boolean>> answers(Member member, UUID... others) {
    var ids = Stream.of(others).map(UUID::toString).collect(Collectors.joining(","));
    var found = new HashMap<UUID, List<Boolean>>();
    for (var entry : read(call("GET", messageable(member, ids), service))) {
      assertThat(entry.propertyNames())
          .containsExactlyInAnyOrder("userId", "allowed", "blockedByMe");
      found.put(
          UUID.fromString(entry.get("userId").asString()),
          List.of(entry.get("allowed").asBoolean(), entry.get("blockedByMe").asBoolean()));
    }
    assertThat(found).hasSize(others.length);
    return found;
  }

  private String read(java.net.http.HttpResponse<String> response, int status) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
    return json.readTree(response.body()).get("code").asString();
  }

  private static Stream<UUID> ids(int count) {
    return IntStream.range(0, count).mapToObj(i -> UUID.randomUUID());
  }

  private java.net.http.HttpResponse<String> summaries(Stream<UUID> ids) {
    return call(
        "GET",
        "/internal/users/summaries?ids="
            + ids.map(UUID::toString).collect(Collectors.joining(",")),
        service);
  }
}
