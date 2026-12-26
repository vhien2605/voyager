package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import vt.voyager.community_service.application.dto.NewPost;
import vt.voyager.community_service.application.port.inbound.PostWritePort;
import vt.voyager.community_service.domain.exception.PostUnavailableException;
import vt.voyager.community_service.domain.value.PostVisibility;

/** TC-029, EC-006, EC-007 và các ô "chia sẻ" của TC-004, TC-006, TC-007: chia sẻ lên trang. */
class PostShareIntegrationTest extends PostShareTestSupport {

  @Autowired PostWritePort writes;
  @Autowired TransactionTemplate transactions;

  private void assertUnavailable(HttpResponse<String> response) {
    var unknown = view(named("Ai"), UUID.randomUUID());
    assertThat(response.statusCode()).as(response.body()).isEqualTo(404);
    assertThat(response.body()).isEqualTo(unknown.body());
  }

  private void assertInvalid(HttpResponse<String> response, String field) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
    assertThat(body(response).path("field").asString()).isEqualTo(field);
  }

  private long outbox() {
    return jdbc.queryForObject("select count(*) from outbox_events", Long.class);
  }

  @Test
  void aSharedPostShowsTheOriginalCountsAndTellsNobody() {
    var a = named(SECRET_NAME);
    var c = named("Cường");
    USERS.befriend(a.id(), c.id());
    var original = original(a, PostVisibility.FRIENDS);
    var before = jdbc.queryForMap("select revision, version, edited_at from posts where id = ?", original);
    long events = outbox();

    var created = share(c, original);

    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    var post = body(created);
    assertThat(post.path("text").asString()).isEqualTo("lời của người chia sẻ");
    assertThat(post.path("visibility").asString()).isEqualTo("PUBLIC");
    assertThat(post.path("sharedPost").path("available").asBoolean()).isTrue();
    var inner = post.path("sharedPost").path("post");
    assertThat(inner.path("id").asString()).isEqualTo(original.toString());
    assertThat(inner.path("text").asString()).isEqualTo(SECRET_TEXT);
    assertThat(inner.path("author").path("displayName").asString()).isEqualTo(SECRET_NAME);
    assertThat(inner.path("sharedPost").isNull()).isTrue();
    assertThat(inner.path("shareCount").asInt()).isEqualTo(1);
    assertThat(inner.path("readOnly").asBoolean()).isFalse();
    assertThat(shareCount(original)).isEqualTo(1);
    assertThat(jdbc.queryForMap("select revision, version, edited_at from posts where id = ?", original))
        .isEqualTo(before);
    assertThat(sends(c)).isEqualTo(1);
    assertThat(outbox()).isEqualTo(events);
  }

  @Test
  void theTextOfASharedPostMayBeEmptyAndItsLevelIsItsOwn() {
    var a = named("An");
    var c = named("Cường");
    var original = stored(a, PostVisibility.PUBLIC);
    for (var text : new String[] {null, "", "   "}) {
      var created = publish(c, sharing(original, text, "ONLY_ME"));

      assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
      assertThat(body(created).path("text").asString()).isEmpty();
      assertThat(body(created).path("visibility").asString()).isEqualTo("ONLY_ME");
    }
    assertInvalid(publish(c, sharing(original, "a".repeat(5001), "PUBLIC")), "text");
    assertInvalid(publish(c, sharing(original, "chữ", "EVERYONE")), "visibility");
    var files = sharing(original, "chữ", "PUBLIC");
    files.put("attachmentIds", List.of(UUID.randomUUID()));
    assertInvalid(publish(c, files), "attachmentIds");
    assertThat(shareCount(original)).isEqualTo(3);
    assertThat(postsOf(c)).isEqualTo(3);
  }

  @Test
  void sharingASharedPostPointsAtTheOriginalAndItsRightIsTheOneThatCounts() {
    var a = named(SECRET_NAME);
    var c = named("Cường");
    var d = named("Dung");
    var stranger = named("Lạ");
    USERS.befriend(a.id(), c.id());
    USERS.befriend(a.id(), d.id());
    var original = original(a, PostVisibility.FRIENDS);
    var ofC = shared(c, original);

    var ofD = body(share(d, ofC));

    assertThat(ofD.path("sharedPost").path("post").path("id").asString())
        .isEqualTo(original.toString());
    assertThat(jdbc.queryForObject("select shared_post_id from posts where id = ?", UUID.class,
            UUID.fromString(ofD.path("id").asString())))
        .isEqualTo(original);
    assertThat(shareCount(original)).isEqualTo(2);
    assertThat(shareCount(ofC)).isZero();

    var refused = share(stranger, ofC);

    assertUnavailable(refused);
    assertNothingOfTheOriginal(refused.body(), a, original);
    assertThat(postsOf(stranger)).isZero();
    assertThat(sends(stranger)).isZero();
    assertThat(shareCount(original)).isEqualTo(2);
  }

  @Test
  void aSharedPostOneCannotSeeCannotBeSharedEvenWhenItsOriginalIsPublic() {
    var a = named("An");
    var c = named("Cường");
    var d = named("Dung");
    var original = stored(a, PostVisibility.PUBLIC);
    var hidden = id(publish(c, sharing(original, "riêng", "ONLY_ME")));

    assertUnavailable(share(d, hidden));
    assertThat(shareCount(original)).isEqualTo(1);
  }

  @Test
  void onlyWhoMayInteractWithTheOriginalMayShareIt() {
    var a = named("An");
    var stranger = named("Lạ");
    var friendsPost = stored(a, PostVisibility.FRIENDS);
    var publicPost = stored(a, PostVisibility.PUBLIC);
    var mine = stored(a, PostVisibility.ONLY_ME);
    var moderator = moderator();
    USERS.block(a.id(), moderator.id());

    assertUnavailable(share(stranger, friendsPost));
    assertUnavailable(share(stranger, mine));
    assertUnavailable(share(stranger, UUID.randomUUID()));
    // Đọc được bằng link nhưng chỉ đọc.
    assertThat(view(moderator, publicPost).statusCode()).isEqualTo(200);
    assertUnavailable(share(moderator, publicPost));
    assertThat(share(a, mine).statusCode()).isEqualTo(201);
    assertThat(List.of(shareCount(friendsPost), shareCount(publicPost), shareCount(mine)))
        .containsExactly(0, 0, 1);
  }

  @Test
  void aReaderWithoutTheRightGetsNothingOfTheOriginalAndItComesBackWhenWidened() {
    var a = named(SECRET_NAME);
    var c = named("Cường");
    var friend = named("Bạn của A");
    var stranger = named("Lạ");
    USERS.befriend(a.id(), c.id());
    USERS.befriend(a.id(), friend.id());
    var original = original(a, PostVisibility.FRIENDS);
    var request = sharing(original, "lời của C", "PUBLIC");
    var ofC = id(publish(c, request));

    var seen = view(stranger, ofC);

    assertThat(body(seen).path("text").asString()).isEqualTo("lời của C");
    assertThat(body(seen).path("sharedPost").path("available").asBoolean()).isFalse();
    assertThat(body(seen).path("sharedPost").path("post").isNull()).isTrue();
    assertNothingOfTheOriginal(seen.body(), a, original);
    assertThat(body(view(friend, ofC)).path("sharedPost").path("available").asBoolean()).isTrue();

    jdbc.update("update posts set visibility = 'ONLY_ME' where id = ?", original);
    var narrowed = view(friend, ofC);
    assertThat(body(narrowed).path("sharedPost").path("available").asBoolean()).isFalse();
    assertNothingOfTheOriginal(narrowed.body(), a, original);
    assertThat(body(view(a, ofC)).path("sharedPost").path("available").asBoolean()).isTrue();
    // Gửi lại lời đã lưu: vẫn trả bài đó, không lộ thêm gì.
    var again = publish(c, request);
    assertThat(again.statusCode()).isEqualTo(200);
    assertNothingOfTheOriginal(again.body(), a, original);
    assertThat(shareCount(original)).isEqualTo(1);

    jdbc.update("update posts set visibility = 'PUBLIC' where id = ?", original);
    assertThat(body(view(stranger, ofC)).path("sharedPost").path("available").asBoolean()).isTrue();
  }

  @Test
  void blockedBrokenAndLockedOriginalsAreNotShownInsideASharedPost() {
    var a = named(SECRET_NAME);
    var c = named("Cường");
    var blocked = named("Bị chặn");
    var moderator = moderator();
    var original = original(a, PostVisibility.PUBLIC);
    var ofC = shared(c, original);
    USERS.block(a.id(), blocked.id());
    USERS.block(a.id(), moderator.id());
    for (var reader : List.of(blocked, moderator)) {
      var seen = view(reader, ofC);
      assertThat(body(seen).path("sharedPost").path("available").asBoolean()).isFalse();
      assertNothingOfTheOriginal(seen.body(), a, original);
    }
    var other = named("Khác");
    jdbc.update("update posts set broken = true where id = ?", original);
    assertNothingOfTheOriginal(view(other, ofC).body(), a, original);
    jdbc.update("update posts set broken = false where id = ?", original);

    var locked = named(SECRET_NAME);
    var ofLocked = original(locked, PostVisibility.PUBLIC);
    jdbc.update("update posts set shared_post_id = ? where id = ?", ofLocked, ofC);
    USERS.lock(locked.id());
    var seen = view(other, ofC);
    assertThat(body(seen).path("sharedPost").path("available").asBoolean()).isFalse();
    assertNothingOfTheOriginal(seen.body(), locked, ofLocked);
  }

  @Test
  void editingASharedPostChangesTextAndLevelOnly() {
    var a = named("An");
    var c = named("Cường");
    var original = stored(a, PostVisibility.PUBLIC);
    var other = stored(a, PostVisibility.PUBLIC);
    var ofC = shared(c, original);

    var change = change(1, "", "FRIENDS");
    change.put("sharedPostId", other);
    var edited = edit(c, ofC, change);

    assertThat(edited.statusCode()).as(edited.body()).isEqualTo(200);
    assertThat(body(edited).path("text").asString()).isEmpty();
    assertThat(body(edited).path("visibility").asString()).isEqualTo("FRIENDS");
    assertThat(body(edited).path("sharedPost").path("post").path("id").asString())
        .isEqualTo(original.toString());
    var files = change(2, "chữ", "PUBLIC");
    files.put("attachmentIds", List.of(UUID.randomUUID()));
    assertInvalid(edit(c, ofC, files), "attachmentIds");
    assertThat(shareCount(original)).isEqualTo(1);
    assertThat(shareCount(other)).isZero();
  }

  @Test
  void deletingASharedPostTakesOneOffAndDeletingTheOriginalLeavesTheSharedPosts() {
    var a = named(SECRET_NAME);
    var c = named("Cường");
    var d = named("Dung");
    var original = original(a, PostVisibility.PUBLIC);
    var ofC = shared(c, original);
    var ofD = shared(d, original);

    assertThat(delete(c, ofC).statusCode()).isEqualTo(204);
    assertThat(shareCount(original)).isEqualTo(1);

    assertThat(delete(a, original).statusCode()).isEqualTo(204);

    var left = view(c, ofD);
    assertThat(left.statusCode()).isEqualTo(200);
    assertThat(body(left).path("text").asString()).isEqualTo("lời của người chia sẻ");
    assertThat(body(left).path("sharedPost").path("available").asBoolean()).isFalse();
    assertNothingOfTheOriginal(left.body(), a, original);
    assertUnavailable(share(c, ofD));
    assertUnavailable(share(c, original));
    assertThat(delete(d, ofD).statusCode()).isEqualTo(204);
  }

  @Test
  void aSharedPostIsOneOfTheFiftyPosts() {
    var a = named("An");
    var c = named("Cường");
    var original = stored(a, PostVisibility.PUBLIC);
    sent(c, 49, Duration.ofHours(1));

    assertThat(share(c, original).statusCode()).isEqualTo(201);
    var refused = share(c, original);

    assertThat(refused.statusCode()).isEqualTo(429);
    assertThat(code(refused)).isEqualTo("POST_LIMIT");
    assertThat(shareCount(original)).isEqualTo(1);
  }

  @Test
  void sendingTheSameShareAgainCountsOnceEvenAfterTheOriginalIsGone() {
    var a = named("An");
    var c = named("Cường");
    var original = stored(a, PostVisibility.PUBLIC);
    var request = sharing(original, "một lần", "PUBLIC");
    var first = id(publish(c, request));

    assertThat(publish(c, request).statusCode()).isEqualTo(200);
    assertThat(shareCount(original)).isEqualTo(1);
    delete(a, original);
    var again = publish(c, request);

    assertThat(again.statusCode()).as(again.body()).isEqualTo(200);
    assertThat(id(again)).isEqualTo(first);
  }

  /** Đổi giữa bước kiểm ngoài giao dịch và bước ghi: phải kiểm lại dưới khoá. */
  @Test
  void anOriginalNarrowedOrDeletedAfterTheCheckRefusesTheWrite() {
    var a = named("An");
    var c = named("Cường");
    for (var change :
        new String[] {
          "update posts set visibility = 'ONLY_ME' where id = ?", "delete from posts where id = ?"
        }) {
      var original = stored(a, PostVisibility.PUBLIC);
      var write =
          writes.prepareCreate(
              c.id(), false, new NewPost(UUID.randomUUID(), "", "PUBLIC", original, null, null));
      jdbc.update(change, original);

      assertThatThrownBy(() -> transactions.executeWithoutResult(status -> writes.create(write)))
          .isInstanceOf(PostUnavailableException.class);
      assertThat(postsOf(c)).isZero();
      assertThat(sends(c)).isZero();
    }
  }

  @Test
  void cardsAnswerEveryAskedIdOnceInOrderAndOnlyWhatTheReaderMaySee() {
    var a = named(SECRET_NAME);
    var friend = named("Bạn");
    var stranger = named("Lạ");
    USERS.befriend(a.id(), friend.id());
    var friendsPost = original(a, PostVisibility.FRIENDS);
    var publicPost = stored(a, PostVisibility.PUBLIC);
    var unknown = UUID.randomUUID();

    var answer = body(cards(friend, publicPost, unknown, friendsPost, publicPost)).path("items");

    assertThat(answer.valueStream().map(it -> it.path("id").asString()))
        .containsExactly(publicPost.toString(), unknown.toString(), friendsPost.toString());
    assertThat(answer.valueStream().map(it -> it.path("available").asBoolean()))
        .containsExactly(true, false, true);
    assertThat(answer.get(2).path("post").path("text").asString()).isEqualTo(SECRET_TEXT);
    assertThat(answer.get(1).path("post").isNull()).isTrue();
    assertThat(answer.get(1).propertyNames()).containsExactlyInAnyOrder("id", "available", "post");

    var refused = cards(stranger, friendsPost);
    assertThat(body(refused).path("items").get(0).path("available").asBoolean()).isFalse();
    assertThat(refused.body())
        .isEqualTo(
            "{\"items\":[{\"id\":\"" + friendsPost + "\",\"available\":false,\"post\":null}]}");
  }

  @Test
  void aCardIsNotOpeningByLinkAndASharedPostCardFollowsTheSameRule() {
    var a = named(SECRET_NAME);
    var c = named("Cường");
    var original = original(a, PostVisibility.PUBLIC);
    var ofC = shared(c, original);
    var moderator = moderator();
    USERS.block(a.id(), moderator.id());

    assertThat(card(moderator, original).path("available").asBoolean()).isFalse();
    JsonNode shared = card(moderator, ofC);
    assertThat(shared.path("available").asBoolean()).isTrue();
    assertThat(shared.path("post").path("sharedPost").path("available").asBoolean()).isFalse();
    assertNothingOfTheOriginal(shared.toString(), a, original);
    assertThat(card(c, ofC).path("post").path("sharedPost").path("post").path("text").asString())
        .isEqualTo(SECRET_TEXT);
  }

  @Test
  void cardsTakeOneToTwentyIds() {
    var a = named("An");
    var twenty = new ArrayList<>();
    for (int i = 0; i < 20; i++) {
      twenty.add(UUID.randomUUID());
    }

    assertThat(body(cards(a, twenty.toArray())).path("items").size()).isEqualTo(20);
    twenty.add(UUID.randomUUID());
    assertInvalid(cards(a, twenty.toArray()), "ids");
    assertInvalid(cards(a), "ids");
    for (var response :
        List.of(
            cards(a, "không-phải-mã"),
            cards(a, UUID.randomUUID(), ""),
            call("GET", POSTS + "/cards", a.token()))) {
      assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
      assertThat(code(response)).isEqualTo("VALIDATION_FAILED");
    }
  }

  @Test
  void cardsNeedASignedInPersonAndNamesThatCanBeAsked() {
    var a = named("An");
    var id = stored(a, PostVisibility.PUBLIC);
    var reader = named("Đọc");
    var path = POSTS + "/cards?ids=" + id;

    assertThat(call("GET", path, null).statusCode()).isEqualTo(401);
    assertThat(call("GET", path, serviceToken("ai.tools.read")).statusCode()).isEqualTo(403);
    USERS.summariesDown = true;
    assertThat(cards(reader, id).statusCode()).isEqualTo(503);
  }
}
