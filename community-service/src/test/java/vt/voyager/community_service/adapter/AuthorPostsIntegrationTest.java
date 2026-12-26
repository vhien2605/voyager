package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static vt.voyager.community_service.domain.value.PostVisibility.FRIENDS;
import static vt.voyager.community_service.domain.value.PostVisibility.ONLY_ME;
import static vt.voyager.community_service.domain.value.PostVisibility.PUBLIC;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** TC-010: bài viết ở trang cá nhân. */
class AuthorPostsIntegrationTest extends FeedTestSupport {

  @Test
  void eachViewerSeesWhatTheirRelationAllowsNewestFirst() {
    var a = named("An");
    var friend = named("Bạn");
    var stranger = named("Lạ");
    USERS.befriend(a.id(), friend.id());
    var first = written(a, PUBLIC, 40);
    var forFriends = written(a, FRIENDS, 30);
    var onlyMe = written(a, ONLY_ME, 20);
    var last = written(a, PUBLIC, 10);
    var broken = written(a, PUBLIC, 5, true);
    written(friend, PUBLIC, 1);

    assertThat(allOfAuthor(a, a.id(), 2))
        .containsExactly(broken, last, onlyMe, forFriends, first);
    assertThat(allOfAuthor(friend, a.id(), 1)).containsExactly(last, forFriends, first);
    assertThat(allOfAuthor(stranger, a.id(), 10)).containsExactly(last, first);
    var body = body(ofAuthor(stranger, a.id(), null, 10));
    assertThat(body.propertyNames()).containsExactlyInAnyOrder("items", "nextCursor");
    assertThat(body.path("items").get(0).path("author").path("displayName").asString())
        .isEqualTo("An");
  }

  @Test
  void blockedLockedAndUnknownPeopleAllLookTheSame() {
    var a = named("An");
    var blocker = named("Đi chặn");
    var blocked = named("Bị chặn");
    var moderator = moderator();
    var viewer = named("Lạ");
    var locked = named("Bị khoá");
    USERS.block(blocker.id(), a.id());
    USERS.block(a.id(), blocked.id());
    USERS.block(a.id(), moderator.id());
    written(a, PUBLIC, 10);
    written(locked, PUBLIC, 10);
    USERS.lock(locked.id());
    var unknown = ofAuthor(viewer, UUID.randomUUID(), null, 10);
    assertThat(unknown.statusCode()).isEqualTo(404);
    assertThat(code(unknown)).isEqualTo("POST_UNAVAILABLE");

    for (var response :
        List.of(
            ofAuthor(blocker, a.id(), null, 10),
            ofAuthor(blocked, a.id(), null, 10),
            ofAuthor(moderator, a.id(), null, 10),
            ofAuthor(viewer, locked.id(), null, 10))) {
      assertThat(response.statusCode()).isEqualTo(404);
      assertThat(response.body()).isEqualTo(unknown.body());
    }
  }

  @Test
  void hiddenPostsAndNoPostsGiveTheSameAnswer() {
    var hiding = named("Ẩn");
    var silent = named("Im");
    var viewer = named("Lạ");
    written(hiding, ONLY_ME, 10);
    written(hiding, FRIENDS, 20);

    var hidden = ofAuthor(viewer, hiding.id(), null, 10);

    assertThat(hidden.statusCode()).isEqualTo(200);
    assertThat(hidden.body()).isEqualTo(ofAuthor(viewer, silent.id(), null, 10).body());
    assertThat(page(hidden).ids()).isEmpty();
    assertThat(page(hidden).next()).isNull();
  }
}
