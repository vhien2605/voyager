package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.community_service.domain.value.PostVisibility;

/** TC-005 và TC-006: mã bài gốc cho messaging-service gửi bài vào cuộc trò chuyện. */
class InternalPostIntegrationTest extends PostShareTestSupport {
  private static final String SCOPE = "posts.internal.read";

  private HttpResponse<String> original(Object post, UUID viewer, String token) {
    return call("GET", "/internal/posts/" + post + "/original?viewerId=" + viewer, token);
  }

  private HttpResponse<String> original(Object post, Member viewer) {
    return original(post, viewer.id(), serviceToken(SCOPE));
  }

  private void sends(UUID post, Member viewer, UUID expected) {
    var response = original(post, viewer);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    assertThat(body(response).path("postId").asString()).isEqualTo(expected.toString());
  }

  /** Cùng thân 404 với API công khai, nên không dò được bài. */
  private void unavailable(UUID post, Member viewer) {
    var response = original(post, viewer);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(404);
    assertThat(code(response)).isEqualTo("POST_UNAVAILABLE");
    assertThat(response.body()).isEqualTo(view(viewer, UUID.randomUUID()).body());
  }

  @Test
  void theViewerGetsTheOriginalOnlyOfAPostTheyMayShare() {
    var author = named(SECRET_NAME);
    var friend = named("Bạn");
    var stranger = named("Lạ");
    var blocked = named("Chặn");
    USERS.befriend(author.id(), friend.id());
    USERS.block(author.id(), blocked.id());
    var open = original(author, PostVisibility.PUBLIC);
    var friends = original(author, PostVisibility.FRIENDS);
    var mine = original(author, PostVisibility.ONLY_ME);

    sends(open, author, open);
    sends(mine, author, mine);
    sends(open, stranger, open);
    sends(friends, friend, friends);
    unavailable(friends, stranger);
    unavailable(mine, friend);
    unavailable(open, blocked);
    unavailable(UUID.randomUUID(), friend);
  }

  @Test
  void aSharedPostStandsForItsOriginalAndFollowsItsRight() {
    var author = named(SECRET_NAME);
    var sharer = named("Chia sẻ");
    var friend = named("Bạn");
    var stranger = named("Lạ");
    USERS.befriend(author.id(), sharer.id());
    USERS.befriend(author.id(), friend.id());
    var original = original(author, PostVisibility.FRIENDS);
    var shared = shared(sharer, original);

    sends(shared, friend, original);
    unavailable(shared, stranger);

    assertThat(delete(author, original).statusCode()).isEqualTo(204);
    unavailable(shared, friend);
    unavailable(original, friend);
  }

  @Test
  void userServiceDownGives503() {
    var author = named("An");
    var post = original(author, PostVisibility.PUBLIC);
    USERS.down = true;

    var response = original(post, member());

    assertThat(response.statusCode()).as(response.body()).isEqualTo(503);
    assertThat(code(response)).isEqualTo("DEPENDENCY_UNAVAILABLE");
  }

  @Test
  void onlyAServiceWithTheScopeMayAsk() {
    var author = named("An");
    var post = original(author, PostVisibility.PUBLIC);

    assertThat(original(post, author.id(), null).statusCode()).isEqualTo(401);
    for (var token :
        List.of(author.token(), moderator().token(), serviceToken("social.internal.read"))) {
      var response = original(post, author.id(), token);
      assertThat(response.statusCode()).as(response.body()).isEqualTo(403);
      assertThat(code(response)).isEqualTo("FORBIDDEN");
    }
    assertThat(original(post, author).statusCode()).isEqualTo(200);
  }
}
