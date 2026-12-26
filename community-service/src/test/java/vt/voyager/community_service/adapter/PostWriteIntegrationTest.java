package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.community_service.adapter.inbound.scheduler.PostCleanupJob;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.PostVisibility;

/** TC-001, TC-006, TC-007: đăng, sửa, xoá bài chữ. */
class PostWriteIntegrationTest extends PostTestSupport {

  @Autowired PostCleanupJob cleanup;
  @Autowired TransactionTemplate transactions;

  private UUID id(HttpResponse<String> response) {
    return UUID.fromString(body(response).path("id").asString());
  }

  private void assertInvalid(HttpResponse<String> response, String field) {
    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(code(response)).isEqualTo("VALIDATION_FAILED");
    assertThat(body(response).path("field").asString()).isEqualTo(field);
  }

  @Test
  void aPostIsSavedExactlyAsTypedAndAnswered201() {
    var a = named("An");
    for (var text :
        new String[] {"a", "a".repeat(5000), "😀".repeat(5000), "<script>alert(1)</script>"}) {
      var created = publish(a, text);

      assertThat(created.statusCode()).isEqualTo(201);
      assertThat(body(created).path("text").asString()).isEqualTo(text);
      assertThat(body(created).path("author").path("displayName").asString()).isEqualTo("An");
      assertThat(body(created).path("version").asInt()).isEqualTo(1);
      assertThat(body(created).path("editedAt").isNull()).isTrue();
      assertThat(body(view(a, id(created))).path("text").asString()).isEqualTo(text);
    }
    assertThat(postsOf(a)).isEqualTo(4);
    assertThat(sends(a)).isEqualTo(4);
  }

  @Test
  void badInputIsRefusedWithoutEchoingItOrSavingAnything() {
    var a = named("An");
    for (var text :
        new String[] {
          "bí mật".repeat(1000), "   ", "\u200B\u200D", "bí mật\u0000", null
        }) {
      var response = publish(a, text);

      assertInvalid(response, "text");
      assertThat(response.body()).doesNotContain("bí mật");
    }
    // Nửa cặp surrogate phải gửi dạng escape: mã hoá UTF-8 đổi nó thành dấu hỏi.
    var half =
        send(
            "POST",
            POSTS,
            a.token(),
            "{\"clientPostId\":\"%s\",\"text\":\"bí mật\\uD83D\",\"visibility\":\"PUBLIC\"}"
                .formatted(UUID.randomUUID()));
    assertInvalid(half, "text");
    assertThat(half.body()).doesNotContain("bí mật");
    assertInvalid(publish(a, draft(UUID.randomUUID(), "chữ", "EVERYONE")), "visibility");
    assertInvalid(publish(a, draft(UUID.randomUUID(), "chữ", null)), "visibility");
    assertInvalid(publish(a, draft(null, "chữ", "PUBLIC")), "clientPostId");
    var shared = draft(UUID.randomUUID(), "chữ", "PUBLIC");
    shared.put("sharedPostId", UUID.randomUUID());
    var gone = publish(a, shared);
    assertThat(gone.statusCode()).isEqualTo(404);
    assertThat(code(gone)).isEqualTo("POST_UNAVAILABLE");
    var files = draft(UUID.randomUUID(), "chữ", "PUBLIC");
    files.put("attachmentIds", List.of(UUID.randomUUID()));
    assertInvalid(publish(a, files), "attachmentIds");
    var mentions = draft(UUID.randomUUID(), "chữ", "PUBLIC");
    var twice = UUID.randomUUID();
    mentions.put("text", "@[1] @[2]");
    mentions.put(
        "mentions",
        List.of(Map.of("number", 1, "userId", twice), Map.of("number", 2, "userId", twice)));
    assertInvalid(publish(a, mentions), "mentions");
    assertThat(postsOf(a) + sends(a)).isZero();

    // Danh sách rỗng là không có gì.
    var empty = draft(UUID.randomUUID(), "chữ", "ONLY_ME");
    empty.put("attachmentIds", List.of());
    empty.put("mentions", List.of());
    assertThat(publish(a, empty).statusCode()).isEqualTo(201);
  }

  @Test
  void aRepeatIsAnsweredWithTheStoredPostBeforeAnythingElseIsChecked() {
    var a = named("An");
    var client = UUID.randomUUID();
    var first = publish(a, draft(client, "lần đầu", "FRIENDS"));
    sent(a, 49, Duration.ofMinutes(1));

    var repeated = publish(a, draft(client, " ", "LẠ"));

    assertThat(repeated.statusCode()).isEqualTo(200);
    assertThat(id(repeated)).isEqualTo(id(first));
    assertThat(body(repeated).path("text").asString()).isEqualTo("lần đầu");
    assertThat(postsOf(a)).isEqualTo(1);
    assertThat(sends(a)).isEqualTo(50);
    // Mã của người khác là bài khác.
    var b = named("Bình");
    assertThat(publish(b, draft(client, "của Bình", "PUBLIC")).statusCode()).isEqualTo(201);
  }

  @Test
  void theFiftyFirstPostWaitsAndDeletingDoesNotGiveTheSendBack() {
    var a = named("An");
    var first = publish(a, "một");
    sent(a, 49, Duration.ofHours(1));
    assertThat(delete(a, id(first)).statusCode()).isEqualTo(204);

    var refused = publish(a, "thứ 51");

    assertThat(refused.statusCode()).isEqualTo(429);
    assertThat(code(refused)).isEqualTo("POST_LIMIT");
    assertThat(Instant.parse(body(refused).path("retryAt").asString()))
        .isBetween(
            Instant.now().plus(Duration.ofHours(22)), Instant.now().plus(Duration.ofHours(23)));
    assertThat(postsOf(a)).isZero();
    assertThat(sends(a)).isEqualTo(50);
  }

  @Test
  void anOldSendStopsCountingAfter24HoursAndTheHourlyJobRemovesIt() {
    var a = named("An");
    sent(a, 1, Duration.ofHours(24).plusSeconds(5));
    sent(a, 49, Duration.ofHours(2));

    assertThat(publish(a, "được").statusCode()).isEqualTo(201);
    cleanup.run();

    assertThat(sends(a)).isEqualTo(50);
    assertThat(publish(a, "không").statusCode()).isEqualTo(429);
  }

  @Test
  void editingReplacesTheContentAndMarksOnlyAChangedText() {
    var a = named("An");
    var created = publish(a, "bản đầu");
    var id = id(created);
    var createdAt = body(created).path("createdAt").asString();

    var narrowed = body(edit(a, id, change(1, "bản đầu", "FRIENDS")));
    var response = edit(a, id, change(2, "bản sau", "FRIENDS"));
    var rewritten = body(response);

    assertThat(narrowed.path("version").asInt()).isEqualTo(2);
    assertThat(narrowed.path("visibility").asString()).isEqualTo("FRIENDS");
    assertThat(narrowed.path("editedAt").isNull()).isTrue();
    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(rewritten.path("version").asInt()).isEqualTo(3);
    assertThat(rewritten.path("text").asString()).isEqualTo("bản sau");
    assertThat(rewritten.path("editedAt").isNull()).isFalse();
    assertThat(rewritten.path("createdAt").asString()).isEqualTo(createdAt);
    assertThat(body(view(a, id)).path("text").asString()).isEqualTo("bản sau");
  }

  @Test
  void aStaleVersionWritesNothingAndBadContentIsRefused() {
    var a = named("An");
    var id = id(publish(a, "bản đầu"));
    edit(a, id, change(1, "bản hai", "PUBLIC"));

    var stale = edit(a, id, change(1, "ghi đè", "ONLY_ME"));

    assertThat(stale.statusCode()).isEqualTo(409);
    assertThat(code(stale)).isEqualTo("VERSION_CONFLICT");
    assertInvalid(edit(a, id, change(2, " ", "PUBLIC")), "text");
    assertInvalid(edit(a, id, change(2, "chữ", "LẠ")), "visibility");
    var noVersion = change(2, "chữ", "PUBLIC");
    noVersion.remove("version");
    assertInvalid(edit(a, id, noVersion), "version");
    var files = change(2, "chữ", "PUBLIC");
    files.put("attachmentIds", List.of(UUID.randomUUID()));
    assertInvalid(edit(a, id, files), "attachmentIds");
    var mentions = change(2, "chữ", "PUBLIC");
    var twice = UUID.randomUUID();
    mentions.put("text", "@[1] @[2]");
    mentions.put(
        "mentions",
        List.of(Map.of("number", 1, "userId", twice), Map.of("number", 2, "userId", twice)));
    assertInvalid(edit(a, id, mentions), "mentions");
    var now = body(view(a, id));
    assertThat(now.path("text").asString()).isEqualTo("bản hai");
    assertThat(now.path("visibility").asString()).isEqualTo("PUBLIC");
    assertThat(now.path("version").asInt()).isEqualTo(2);
  }

  @Test
  void narrowingTakesEffectOnTheNextRead() {
    var a = named("An");
    var stranger = named("Lạ");
    var id = id(publish(a, "công khai"));
    assertThat(view(stranger, id).statusCode()).isEqualTo(200);

    edit(a, id, change(1, "công khai", "ONLY_ME"));

    assertThat(view(stranger, id).statusCode()).isEqualTo(404);
  }

  @Test
  void aModeratorWhoIsNotTheAuthorCannotEditOrDeleteHere() {
    var a = named("An");
    var id = stored(a, PostVisibility.PUBLIC);
    var moderator = moderator();

    assertThat(code(edit(moderator, id, change(1, "x", "PUBLIC")))).isEqualTo("NOT_POST_AUTHOR");
    assertThat(code(delete(moderator, id))).isEqualTo("NOT_POST_AUTHOR");
    assertThat(postsOf(a)).isEqualTo(1);
  }

  @Test
  void aDeletedPostIsGoneFromTheTableAndFromEveryRead() {
    var a = named("An");
    var other = publish(a, "ở lại");
    var id = id(publish(a, "sẽ xoá"));

    var deleted = delete(a, id);

    assertThat(deleted.statusCode()).isEqualTo(204);
    assertThat(view(a, id).statusCode()).isEqualTo(404);
    assertThat(delete(a, id).statusCode()).isEqualTo(404);
    assertThat(edit(a, id, change(1, "x", "PUBLIC")).statusCode()).isEqualTo(404);
    assertThat(postsOf(a)).isEqualTo(1);
    assertThat(view(a, id(other)).statusCode()).isEqualTo(200);
  }

  /** Dòng bài bị giao dịch khác giữ quá 2 giây: 409, không ghi gì. */
  @Test
  void waitingTooLongForTheRowIsAConflict() {
    var a = named("An");
    var id = id(publish(a, "đang bị giữ"));

    transactions.executeWithoutResult(
        status -> {
          posts.lock(new PostId(id));
          for (var response :
              List.of(edit(a, id, change(1, "x", "PUBLIC")), delete(a, id))) {
            assertThat(response.statusCode()).isEqualTo(409);
            assertThat(code(response)).isEqualTo("CONFLICT");
          }
        });

    assertThat(body(view(a, id)).path("version").asInt()).isEqualTo(1);
  }

  @Test
  void writesAre503WhenTheCircleCannotBeAsked() {
    var a = named("An");
    var id = stored(a, PostVisibility.PUBLIC);
    USERS.circleStatus = 500;

    for (var response :
        List.of(
            publish(a, "chữ"), edit(a, id, change(1, "x", "PUBLIC")), delete(a, id))) {
      assertThat(response.statusCode()).isEqualTo(503);
    }
    assertThat(postsOf(a)).isEqualTo(1);
    assertThat(sends(a)).isZero();
  }

  /** Token còn được nhận mà tài khoản đã khoá: vẫn không được trả 500. */
  @Test
  void aLockedAuthorWhoseTokenStillWorksNeverGetsAServerError() {
    var a = named("An");
    var client = UUID.randomUUID();
    USERS.lock(a.id());

    var created = publish(a, draft(client, "chữ", "PUBLIC"));
    var repeated = publish(a, draft(client, "chữ", "PUBLIC"));
    var edited = edit(a, id(created), change(1, "chữ mới", "PUBLIC"));

    assertThat(List.of(created.statusCode(), repeated.statusCode(), edited.statusCode()))
        .containsExactly(201, 200, 200);
  }

  @Test
  void onlyModeratorsAndAboveReachTheModerationPaths() {
    var path = "/api/moderation/posts/" + UUID.randomUUID();

    var user = call("DELETE", path, member().token());

    assertThat(user.statusCode()).isEqualTo(403);
    assertThat(code(user)).isEqualTo("FORBIDDEN");
    for (var role : List.of("MODERATOR", "ADMIN", "SUPER_ADMIN")) {
      var allowed = token(UUID.randomUUID(), KEY, List.of("USER", role), 300);
      assertThat(call("DELETE", path, allowed).statusCode()).isNotIn(401, 403, 503);
    }
    assertThat(call("DELETE", path, null).statusCode()).isEqualTo(401);
  }
}
