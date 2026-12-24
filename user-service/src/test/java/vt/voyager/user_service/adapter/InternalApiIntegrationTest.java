package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vt.voyager.user_service.adapter.inbound.scheduler.FriendRequestLogCleanupJob;

/** TC-023 và phần user-service của TC-018 (M16). */
class InternalApiIntegrationTest extends SocialTestSupport {
  private final String service = serviceToken("social.internal.read");
  @Autowired FriendRequestLogCleanupJob cleanup;

  @Test
  void onlyTheRightScopeGetsIn() {
    var an = member();
    for (String path :
        List.of("/internal/users/summaries?ids=" + an.id(), friendIds(an))) {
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
