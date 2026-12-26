package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Phần user-service của TC-005 (M17). */
class CircleApiIntegrationTest extends SocialTestSupport {
  private final String service = serviceToken("social.internal.read");

  @Test
  void onlyTheRightScopeGetsIn() {
    var an = member();
    var path = circle(an.id());

    assertThat(call("GET", path, null).statusCode()).isEqualTo(401);
    assertThat(call("GET", path, an.token()).statusCode()).isEqualTo(403);
    assertThat(call("GET", path, serviceToken("profile.ai.read")).statusCode()).isEqualTo(403);
    assertThat(call("GET", path, service).statusCode()).isEqualTo(200);
    assertThat(call("GET", "/internal/social/users/khong-phai-uuid/circle", service).statusCode())
        .isEqualTo(400);
  }

  @Test
  void anUnknownPersonHasAnEmptyCircle() {
    var found = read(call("GET", circle(UUID.randomUUID()), service));

    assertThat(found.propertyNames())
        .containsExactlyInAnyOrder("friendIds", "followingIds", "blockedIds");
    for (String list : List.of("friendIds", "followingIds", "blockedIds")) {
      assertThat(found.get(list).isArray()).isTrue();
      assertThat(found.get(list)).isEmpty();
    }
  }

  @Test
  void friendsAndFollowedPeopleLeaveLockedAccountsOut() {
    var an = member();
    var friend = member();
    var lockedFriend = member();
    var followed = member();
    var lockedFollowed = member();
    var invited = member();
    var follower = member();
    befriend(an, friend);
    befriend(lockedFriend, an);
    follow(an, followed);
    follow(an, lockedFollowed);
    follow(follower, an);
    invite(an, invited);
    lockAccount(lockedFriend, true);
    lockAccount(lockedFollowed, true);

    var found = read(call("GET", circle(an.id()), service));

    assertThat(ids(found, "friendIds")).containsExactly(friend.id());
    // Bạn bè cũng theo dõi nhau.
    assertThat(ids(found, "followingIds")).containsExactlyInAnyOrder(friend.id(), followed.id());
    assertThat(ids(found, "blockedIds")).isEmpty();
    lockAccount(lockedFriend, false);
    lockAccount(lockedFollowed, false);
  }

  @Test
  void blockedPeopleAreEverybodyInABlockEitherWayLockedOrNot() {
    var an = member();
    var iBlocked = member();
    var blockedMe = member();
    var both = member();
    var lockedOne = member();
    var bystander = member();
    block(an, iBlocked);
    block(blockedMe, an);
    block(an, both);
    block(both, an);
    block(lockedOne, an);
    block(bystander, iBlocked);
    lockAccount(lockedOne, true);

    var found = read(call("GET", circle(an.id()), service));

    assertThat(ids(found, "blockedIds"))
        .containsExactlyInAnyOrder(iBlocked.id(), blockedMe.id(), both.id(), lockedOne.id());
    lockAccount(lockedOne, false);
  }

  @Test
  void followingIsCappedAtTheFiveThousandMostRecentlyFollowed() {
    var an = member();
    // Người thứ n được theo dõi muộn hơn người thứ n - 1.
    jdbc.update(
        "with g as materialized (select gen_random_uuid() as id, n"
            + " from generate_series(1, 5001) n),"
            + " people as (insert into users (user_id, email, display_name, language, currency)"
            + " select id, id || '@circle.test', 'Được theo dõi', 'vi', 'VND' from g)"
            + " insert into user_follows (follower_id, followee_id, created_at)"
            + " select ?, id, timestamptz '2026-01-01' + make_interval(secs => n) from g",
        an.id());
    var newestFirst =
        jdbc.queryForList(
            "select followee_id from user_follows where follower_id = ? order by created_at desc",
            UUID.class,
            an.id());
    try {
      var found = followingOf(an);

      assertThat(found).containsExactlyElementsOf(newestFirst.subList(0, 5000));

      // Người bị khoá không chiếm chỗ trong 5.000.
      jdbc.update("update users set locked = true where user_id = ?", newestFirst.get(0));
      found = followingOf(an);

      assertThat(found).containsExactlyElementsOf(newestFirst.subList(1, 5001));
    } finally {
      jdbc.update("delete from user_follows where follower_id = ?", an.id());
      jdbc.update("delete from users where email like '%@circle.test'");
    }
  }

  private void block(Member me, Member other) {
    assertThat(call("PUT", "/api/users/me/blocks/" + other.id(), me.token()).statusCode())
        .isEqualTo(204);
  }

  /** 5.000 id dài hơn giới hạn đọc JSON của service (giới hạn đó là cho thân request). */
  private List<UUID> followingOf(Member member) {
    var response = call("GET", circle(member.id()), service);
    assertThat(response.statusCode()).isEqualTo(200);
    return ids(JsonMapper.builder().build().readTree(response.body()), "followingIds");
  }

  private static String circle(UUID user) {
    return "/internal/social/users/" + user + "/circle";
  }

  private static List<UUID> ids(JsonNode circle, String list) {
    var found = new ArrayList<UUID>();
    circle.get(list).forEach(id -> found.add(UUID.fromString(id.asString())));
    return found;
  }
}
