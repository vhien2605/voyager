package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.community_service.domain.value.PostVisibility;

/** TC-019: viết bình luận và trả lời. */
class CommentIntegrationTest extends CommentTestSupport {

  @Test
  void aCommentAnswersWithEveryFieldAndCounts() {
    var a = named("An");
    var b = named("Bình");
    var post = openPost(a);

    var response = comment(b, post, "chào");

    assertThat(response.statusCode()).isEqualTo(201);
    var comment = body(response);
    assertThat(comment.propertyNames())
        .containsExactlyInAnyOrder(
            "id", "postId", "rootId", "author", "text", "createdAt", "editedAt", "version",
            "replyCount", "reactions", "attachment", "mentions");
    assertThat(comment.path("postId").asString()).isEqualTo(post.toString());
    assertThat(comment.path("rootId").isNull()).isTrue();
    assertThat(comment.path("author").path("displayName").asString()).isEqualTo("Bình");
    assertThat(comment.path("text").asString()).isEqualTo("chào");
    assertThat(comment.path("version").asInt()).isEqualTo(1);
    assertThat(comment.path("editedAt").isNull()).isTrue();
    assertThat(comment.path("attachment").isNull()).isTrue();
    assertThat(comment.path("mentions").isArray()).isTrue();
    assertThat(comment.path("reactions").path("total").asInt(-1)).isZero();
    assertThat(commentCount(post)).isEqualTo(1);
    assertThat(body(view(a, post)).path("commentCount").asInt()).isEqualTo(1);
  }

  @Test
  void textIsOneToTwoThousandCodePointsAndVisible() {
    var a = named("An");
    var post = openPost(a);

    assertThat(comment(a, post, "x").statusCode()).isEqualTo(201);
    assertThat(comment(a, post, "😀".repeat(2000)).statusCode()).isEqualTo(201);
    for (var text : new String[] {"😀".repeat(2001), "", "   \n", "\u200B", "a\u0000"}) {
      var refused = comment(a, post, text);
      assertThat(refused.statusCode()).as("độ dài " + text.length()).isEqualTo(400);
      assertThat(code(refused)).isEqualTo("VALIDATION_FAILED");
      assertThat(body(refused).path("field").asString()).isEqualTo("text");
    }
    // Nửa surrogate phải gửi bằng mã thoát: mã hoá UTF-8 ở phía gửi sẽ thay nó bằng dấu hỏi.
    var half =
        send(
            "POST",
            POSTS + "/" + post + "/comments",
            a.token(),
            "{\"clientCommentId\":\"" + UUID.randomUUID() + "\",\"text\":\"a\\uD800\"}");
    assertThat(half.statusCode()).isEqualTo(400);
    assertThat(rows(post)).isEqualTo(2);
  }

  @Test
  void picturesAreRefusedForNow() {
    var a = named("An");
    var post = openPost(a);
    var path = POSTS + "/" + post + "/comments";
    var start = "{\"clientCommentId\":\"" + UUID.randomUUID() + "\",\"text\":\"a\",";

    var picture =
        send("POST", path, a.token(), start + "\"attachmentId\":\"" + UUID.randomUUID() + "\"}");
    var twice =
        send(
            "POST",
            path,
            a.token(),
            start.replace("\"a\",", "\"@[1] @[2]\",")
                + "\"mentions\":[{\"number\":1,\"userId\":\""
                + a.id()
                + "\"},{\"number\":2,\"userId\":\""
                + a.id()
                + "\"}]}");
    var none = send("POST", path, a.token(), start + "\"mentions\":[]}");

    assertThat(body(picture).path("field").asString()).isEqualTo("attachmentId");
    assertThat(body(twice).path("field").asString()).isEqualTo("mentions");
    assertThat(none.statusCode()).isEqualTo(201);
    assertThat(rows(post)).isEqualTo(1);
  }

  @Test
  void theSameClientIdAnswersWithTheStoredComment() {
    var a = named("An");
    var post = openPost(a);
    var clientId = UUID.randomUUID();
    var first = comment(a, post, clientId, null, "một");
    commenting(a, post, false);

    var again = comment(a, post, clientId, null, "hai");

    assertThat(first.statusCode()).isEqualTo(201);
    assertThat(again.statusCode()).isEqualTo(200);
    assertThat(body(again)).isEqualTo(body(first));
    assertThat(rows(post)).isEqualTo(1);
  }

  @Test
  void aReplyToAReplyJoinsTheBranch() {
    var a = named("An");
    var post = openPost(a);
    var root = said(a, post, null, "gốc");
    var reply = said(a, post, root, "trả lời");

    var deeper = comment(a, post, UUID.randomUUID(), reply, "trả lời câu trả lời");

    assertThat(body(deeper).path("rootId").asString()).isEqualTo(root.toString());
    assertThat(body(one(a, root)).path("comment").path("replyCount").asInt()).isEqualTo(2);
    assertThat(commentCount(post)).isEqualTo(3);
    assertThat(brokenBranches(post)).isZero();
  }

  @Test
  void theAnsweredCommentMustBeOfThisPostAndVisible() {
    var a = named("An");
    var b = named("Bình");
    var c = named("Chi");
    var post = openPost(a);
    var other = said(a, openPost(a), null, "bài khác");
    var ofBlocked = said(b, post, null, "của B");
    var underBlocked = said(a, post, ofBlocked, "dưới nhánh B");
    USERS.block(c.id(), b.id());

    for (var target : new UUID[] {other, ofBlocked, underBlocked, UUID.randomUUID()}) {
      var response = comment(c, post, UUID.randomUUID(), target, "x");
      assertThat(response.statusCode()).isEqualTo(404);
      assertThat(code(response)).isEqualTo("COMMENT_UNAVAILABLE");
    }
    assertThat(rows(post)).isEqualTo(2);
  }

  @Test
  void aPostOutOfReachIsNotThereAndClosedCommentsRefuseEveryone() {
    var a = named("An");
    var b = named("Bình");
    var narrowed = stored(a, PostVisibility.ONLY_ME);
    var post = openPost(a);

    var hidden = comment(b, narrowed, "x");
    commenting(a, post, false);

    assertThat(hidden.statusCode()).isEqualTo(404);
    assertThat(code(hidden)).isEqualTo("POST_UNAVAILABLE");
    for (var who : new Member[] {a, b}) {
      var response = comment(who, post, "x");
      assertThat(response.statusCode()).isEqualTo(403);
      assertThat(code(response)).isEqualTo("COMMENTS_CLOSED");
    }
    assertThat(rows(post)).isZero();
  }
}
