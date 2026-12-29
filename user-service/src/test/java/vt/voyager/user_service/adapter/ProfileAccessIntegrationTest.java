package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** TC-008: API nội bộ "được xem hồ sơ không" phải khớp đúng trang hồ sơ công khai. */
class ProfileAccessIntegrationTest extends SocialTestSupport {
  private final String service = serviceToken("social.internal.read");

  @Test
  void theAnswerMatchesTheProfilePageForEveryRelationAndLevel() {
    for (String level : List.of("MEMBERS", "FRIENDS", "ONLY_ME")) {
      var owner = member();
      var friend = member();
      var stranger = member();
      var invited = member();
      var inviting = member();
      var follower = member();
      var blockedByOwner = member();
      var blockingOwner = member();
      befriend(owner, friend);
      invite(owner, invited);
      invite(inviting, owner);
      assertThat(follow(follower, owner).statusCode()).isEqualTo(200);
      befriend(owner, blockedByOwner);
      block(owner, blockedByOwner);
      block(blockingOwner, owner);
      assertThat(visibility(owner, level).statusCode()).isEqualTo(200);

      boolean members = level.equals("MEMBERS");
      assertAccess(level + " chính mình", owner, owner, true);
      assertAccess(level + " bạn", friend, owner, !level.equals("ONLY_ME"));
      for (var other : List.of(stranger, invited, inviting, follower)) {
        assertAccess(level + " chưa là bạn", other, owner, members);
      }
      assertAccess(level + " bị chủ chặn", blockedByOwner, owner, false);
      assertAccess(level + " chặn chủ", blockingOwner, owner, false);

      lockAccount(owner, true);
      assertAccess(level + " chủ bị khoá", friend, owner, false);
      assertAccess(level + " chủ bị khoá, tự xem", owner, owner, false);
      lockAccount(owner, false);
    }
  }

  @Test
  void anUnknownAccountIsSimplyNotVisible() {
    var viewer = member();

    var response = access(viewer.id(), UUID.randomUUID(), service);

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body()).isEqualTo("{\"visible\":false}");
  }

  @Test
  void onlyTheSocialScopeAsks() {
    var an = member();

    assertThat(access(an.id(), an.id(), null).statusCode()).isEqualTo(401);
    assertThat(access(an.id(), an.id(), an.token()).statusCode()).isEqualTo(403);
    assertThat(access(an.id(), an.id(), serviceToken("users.index.read")).statusCode())
        .isEqualTo(403);
    assertThat(
            call("GET", "/internal/social/users/" + an.id() + "/profiles/x/access", service)
                .statusCode())
        .isEqualTo(400);
  }

  /** Oracle: trang hồ sơ công khai; có {@code styles} nghĩa là được xem đủ. */
  private void assertAccess(String name, Member viewer, Member owner, boolean expected) {
    var page = view(viewer, owner);
    boolean full = page.statusCode() == 200 && json.readTree(page.body()).has("styles");
    var answer = read(access(viewer.id(), owner.id(), service)).get("visible").asBoolean();

    assertThat(full).as("trang hồ sơ: " + name).isEqualTo(expected);
    assertThat(answer).as("API nội bộ: " + name).isEqualTo(full);
  }

  private HttpResponse<String> access(UUID viewer, UUID owner, String token) {
    return call(
        "GET", "/internal/social/users/" + viewer + "/profiles/" + owner + "/access", token);
  }

  private void block(Member me, Member other) {
    assertThat(call("PUT", "/api/users/me/blocks/" + other.id(), me.token()).statusCode())
        .isEqualTo(204);
  }
}
