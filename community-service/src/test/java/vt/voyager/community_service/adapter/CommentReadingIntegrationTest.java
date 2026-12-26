package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.community_service.domain.value.PostVisibility;

/** TC-020: đọc bình luận, ẩn theo chặn và khoá. */
class CommentReadingIntegrationTest extends CommentTestSupport {

  /** Chèn thẳng, để không vướng giới hạn 30 bình luận một phút. */
  private UUID seeded(Member author, UUID post, UUID root, int secondsAgo) {
    var id = UUID.randomUUID();
    jdbc.update(
        "insert into post_comments (id, post_id, root_id, author_id, client_comment_id, body,"
            + " created_at) values (?, ?, ?, ?, gen_random_uuid(), 'x',"
            + " now() - make_interval(secs => ?))",
        id,
        post,
        root,
        author.id(),
        secondsAgo);
    jdbc.update("update posts set comment_count = comment_count + 1 where id = ?", post);
    if (root != null) {
      jdbc.update("update post_comments set reply_count = reply_count + 1 where id = ?", root);
    }
    return id;
  }

  @Test
  void rootsNewestFirstRepliesOldestFirstWithoutRepeatsWhileOthersArrive() {
    var a = named("An");
    var post = openPost(a);
    var roots = new ArrayList<UUID>();
    for (int i = 0; i < 45; i++) {
      roots.add(seeded(a, post, null, 100 - i));
    }
    var replies = new ArrayList<UUID>();
    for (int i = 0; i < 12; i++) {
      replies.add(seeded(a, post, roots.getFirst(), 50 - i));
    }

    var first = body(roots(a, post, ""));
    for (int i = 0; i < 5; i++) {
      seeded(a, post, null, 0);
    }
    var seen = new ArrayList<>(ids(first));
    for (var page = first; !page.path("nextCursor").isNull(); seen.addAll(ids(page))) {
      page = body(roots(a, post, "?size=20&cursor=" + page.path("nextCursor").asString()));
    }

    assertThat(ids(first)).hasSize(10);
    assertThat(seen).containsExactlyElementsOf(roots.reversed());
    assertThat(all(a, COMMENTS + "/" + roots.getFirst() + "/replies?size=5"))
        .containsExactlyElementsOf(replies);
    assertThat(ids(body(replies(a, roots.getFirst(), "")))).hasSize(10);
  }

  @Test
  void wrongSizeAndCursorAreRefused() {
    var a = named("An");
    var post = openPost(a);
    var root = said(a, post, null, "gốc");

    for (var query : new String[] {"?size=0", "?size=21", "?cursor=rac"}) {
      assertThat(roots(a, post, query).statusCode()).as(query).isEqualTo(400);
      assertThat(replies(a, root, query).statusCode()).as(query).isEqualTo(400);
    }
  }

  @Test
  void blocksAndLocksHideTheWriterAndTheWholeBranch() {
    var a = named("An");
    var b = named("Bị chủ bài chặn");
    var c = named("Chi");
    var d = named("Dung");
    var viewer = named("Lạ");
    var moderator = moderator();
    USERS.name(moderator.id(), "Mod");
    var post = openPost(a);
    var ofB = said(b, post, null, "B");
    var underB = said(viewer, post, ofB, "dưới B");
    var ofC = said(c, post, null, "C");
    var underC = said(viewer, post, ofC, "dưới C");
    var plain = said(viewer, post, null, "thường");
    var cUnderPlain = said(c, post, plain, "C trả lời");
    USERS.block(a.id(), b.id());
    USERS.block(d.id(), c.id());
    USERS.block(moderator.id(), c.id());
    forgetCircles(a, b, c, d, viewer, moderator);

    // Người bị chủ bài chặn thì cả bài cũng không xem được.
    assertThat(code(roots(b, post, ""))).isEqualTo("POST_UNAVAILABLE");
    assertHidden(b, ofB, underB);
    for (var who : List.of(a, c, viewer, moderator)) {
      assertThat(seen(who, post, ofB)).doesNotContain(ofB, underB);
      assertHidden(who, ofB, underB);
    }
    assertThat(seen(d, post, plain)).containsExactly(plain);
    assertHidden(d, ofC, underC, cUnderPlain);
    // Kiểm duyệt viên ở bài Công khai: việc chính mình chặn ai không tính.
    assertThat(seen(moderator, post, plain)).containsExactly(plain, ofC, cUnderPlain);
    assertThat(body(one(moderator, underC)).path("root").path("id").asString())
        .isEqualTo(ofC.toString());
    assertThat(body(view(viewer, post)).path("commentCount").asInt()).isEqualTo(6);

    USERS.lock(c.id());
    forgetCircles(a, b, c, d, viewer, moderator);
    redis.delete("community:user-summary:" + c.id());
    for (var who : List.of(a, viewer, moderator)) {
      assertThat(seen(who, post, plain)).containsExactly(plain);
      assertHidden(who, ofC, underC, cUnderPlain);
      assertThat(replies(who, ofC, "").statusCode()).isEqualTo(404);
    }
    assertThat(commentCount(post)).isEqualTo(6);

    USERS.unlock(c.id());
    redis.delete("community:user-summary:" + c.id());
    USERS.befriend(a.id(), b.id());
    forgetCircles(a, b, c, d, viewer, moderator);
    assertThat(seen(viewer, post, plain)).containsExactly(plain, ofC, ofB, cUnderPlain);
    assertThat(one(viewer, underB).statusCode()).isEqualTo(200);
  }

  /** Trên bài Bạn bè kiểm duyệt viên không được bỏ qua việc mình chặn ai. */
  @Test
  void aModeratorsOwnBlocksCountOutsidePublicPosts() {
    var a = named("An");
    var c = named("Chi");
    var moderator = moderator();
    USERS.name(moderator.id(), "Mod");
    USERS.befriend(a.id(), moderator.id());
    USERS.befriend(a.id(), c.id());
    var post = stored(a, PostVisibility.FRIENDS);
    var ofC = said(c, post, null, "C");
    USERS.block(moderator.id(), c.id());
    forgetCircles(moderator);

    assertThat(ids(body(roots(moderator, post, "")))).isEmpty();
    assertThat(one(moderator, ofC).statusCode()).isEqualTo(404);
  }

  @Test
  void lockedWritersDoNotEndTheListAndTheReadGoesOn() {
    var a = named("An");
    var locked = named("Khoá");
    var post = openPost(a);
    var old = seeded(a, post, null, 500);
    for (int i = 0; i < 60; i++) {
      seeded(locked, post, null, 100 - i);
    }
    var recent = seeded(a, post, null, 0);
    USERS.lock(locked.id());

    var page = body(roots(a, post, "?size=10"));

    // Năm vòng 10 dòng chưa tới bài cũ: trang ngắn nhưng còn đọc tiếp được.
    assertThat(ids(page)).containsExactly(recent);
    assertThat(page.path("nextCursor").isNull()).isFalse();
    assertThat(all(a, POSTS + "/" + post + "/comments?size=10")).containsExactly(recent, old);
  }

  @Test
  void userServiceDownIsAnErrorNotAnEmptyList() {
    var a = named("An");
    var post = openPost(a);
    said(named("Bình"), post, null, "x");
    redis.delete(redis.keys("community:user-summary:*"));
    USERS.summariesDown = true;

    var response = roots(a, post, "");

    assertThat(response.statusCode()).isEqualTo(503);
    assertThat(code(response)).isEqualTo("DEPENDENCY_UNAVAILABLE");
  }

  /** Ma trận TC-004 của bình luận: không thấy bài thì mọi đường trả đúng như mã không tồn tại. */
  @Test
  void commentPathsOfAnUnreadablePostLookLikeUnknownIds() {
    var a = named("An");
    var stranger = named("Lạ");
    var post = stored(a, PostVisibility.ONLY_ME);
    var id = said(a, post, null, "riêng tư");
    var unknown = UUID.randomUUID();

    for (var pair :
        List.of(
            List.of(one(stranger, id), one(stranger, unknown)),
            List.of(replies(stranger, id, ""), replies(stranger, unknown, "")),
            List.of(edit(stranger, id, 1, "y"), edit(stranger, unknown, 1, "y")),
            List.of(remove(stranger, id), remove(stranger, unknown)))) {
      assertThat(pair.get(0).statusCode()).isEqualTo(404);
      assertThat(code(pair.get(0))).isEqualTo("COMMENT_UNAVAILABLE");
      assertThat(pair.get(0).body()).isEqualTo(pair.get(1).body());
    }
    assertThat(rows(post)).isEqualTo(1);
    for (var response :
        List.of(
            call("GET", COMMENTS + "/" + id, serviceToken("social.internal.read")),
            call("GET", COMMENTS + "/" + id, null))) {
      assertThat(response.statusCode()).isIn(401, 403);
      assertThat(response.body()).doesNotContain("riêng tư");
    }
  }

  private void forgetCircles(Member... members) {
    for (var member : members) {
      redis.delete("community:circle:" + member.id());
    }
  }

  /** Mọi bình luận gốc người này thấy, rồi mọi câu trả lời dưới {@code branch} nếu mở được. */
  private List<UUID> seen(Member who, UUID post, UUID branch) {
    var ids = new ArrayList<>(all(who, POSTS + "/" + post + "/comments?size=20"));
    if (replies(who, branch, "").statusCode() == 200) {
      ids.addAll(all(who, COMMENTS + "/" + branch + "/replies?size=20"));
    }
    return ids;
  }

  private void assertHidden(Member who, UUID... comments) {
    var unknown = one(who, UUID.randomUUID());
    for (var id : comments) {
      var response = one(who, id);
      assertThat(response.statusCode()).isEqualTo(404);
      assertThat(response.body()).isEqualTo(unknown.body());
    }
  }
}
