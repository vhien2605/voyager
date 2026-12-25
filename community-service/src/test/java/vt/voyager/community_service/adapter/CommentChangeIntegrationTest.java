package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.community_service.domain.value.PostVisibility;

/** TC-021 (d, e), FR-016, FR-017: sửa, xoá, tắt bình luận. */
class CommentChangeIntegrationTest extends CommentTestSupport {

  @Test
  void theWriterEditsAndTheCommentShowsIt() {
    var a = named("An");
    var post = openPost(a);
    var id = said(a, post, null, "cũ");

    var same = edit(a, id, 1, "cũ");
    var changed = edit(a, id, 2, "mới");

    assertThat(same.statusCode()).isEqualTo(200);
    assertThat(body(same).path("editedAt").isNull()).isTrue();
    assertThat(changed.statusCode()).isEqualTo(200);
    assertThat(body(changed).path("text").asString()).isEqualTo("mới");
    assertThat(body(changed).path("version").asInt()).isEqualTo(3);
    assertThat(body(changed).path("editedAt").asString()).endsWith("Z");
    assertThat(body(one(a, id)).path("comment").path("text").asString()).isEqualTo("mới");
  }

  @Test
  void answersComeInTheOrderNotThereThenNotYoursThenStale() {
    var a = named("An");
    var b = named("Bình");
    var c = named("Chi");
    var post = openPost(a);
    var id = said(b, post, null, "của B");

    assertThat(code(edit(c, id, 9, "x"))).isEqualTo("NOT_COMMENT_AUTHOR");
    assertThat(code(edit(a, id, 1, "x"))).isEqualTo("NOT_COMMENT_AUTHOR");
    assertThat(code(remove(c, id))).isEqualTo("NOT_COMMENT_AUTHOR");
    assertThat(code(edit(b, id, 9, "x"))).isEqualTo("VERSION_CONFLICT");
    assertThat(edit(b, id, 9, "x").statusCode()).isEqualTo(409);
    assertThat(edit(b, id, 1, " ").statusCode()).isEqualTo(400);
    commenting(a, post, false);
    var closed = edit(b, id, 9, "x");
    assertThat(closed.statusCode()).isEqualTo(403);
    assertThat(code(closed)).isEqualTo("COMMENTS_CLOSED");
    assertThat(code(edit(c, id, 9, "x"))).isEqualTo("NOT_COMMENT_AUTHOR");
    assertThat(body(one(b, id)).path("comment").path("text").asString()).isEqualTo("của B");
    USERS.block(a.id(), c.id());
    redis.delete("community:circle:" + c.id());
    assertThat(edit(c, id, 1, "x").statusCode()).isEqualTo(404);
    assertThat(remove(c, id).statusCode()).isEqualTo(404);
    assertThat(rows(post)).isEqualTo(1);
  }

  @Test
  void deletingARootTakesItsRepliesAlsoWhileClosed() {
    var a = named("An");
    var b = named("Bình");
    var post = openPost(a);
    var root = said(b, post, null, "gốc");
    for (int i = 0; i < 7; i++) {
      said(a, post, root, "trả lời " + i);
    }
    var kept = said(a, post, null, "ở lại");
    var reply = said(b, post, kept, "của B");
    commenting(a, post, false);

    assertThat(remove(a, root).statusCode()).isEqualTo(204);
    assertThat(commentCount(post)).isEqualTo(2);
    assertThat(rows(post)).isEqualTo(2);
    assertThat(remove(b, reply).statusCode()).isEqualTo(204);
    assertThat(commentCount(post)).isEqualTo(1);
    assertThat(body(one(a, kept)).path("comment").path("replyCount").asInt()).isZero();
    assertThat(code(remove(a, root))).isEqualTo("COMMENT_UNAVAILABLE");
  }

  @Test
  void onlyTheAuthorTurnsCommentingOffAndOn() {
    var a = named("An");
    var b = named("Bình");
    var post = openPost(a);
    var hidden = stored(a, PostVisibility.ONLY_ME);

    assertThat(code(commenting(b, post, false))).isEqualTo("NOT_POST_AUTHOR");
    assertThat(code(commenting(b, hidden, false))).isEqualTo("POST_UNAVAILABLE");
    assertThat(code(commenting(a, UUID.randomUUID(), false))).isEqualTo("POST_UNAVAILABLE");
    assertThat(commenting(a, post, false).statusCode()).isEqualTo(204);
    assertThat(commenting(a, post, false).statusCode()).isEqualTo(204);
    var view = body(view(a, post));
    assertThat(view.path("commentsOpen").asBoolean()).isFalse();
    assertThat(view.path("version").asInt()).isEqualTo(1);
    assertThat(view.path("editedAt").isNull()).isTrue();
    assertThat(commenting(a, post, true).statusCode()).isEqualTo(204);
    assertThat(comment(b, post, "lại được").statusCode()).isEqualTo(201);
    assertThat(send("PUT", POSTS + "/" + post + "/commenting", a.token(), "{}").statusCode())
        .isEqualTo(400);
  }
}
