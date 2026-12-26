package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;

/**
 * TC-006: mỗi cặp 50 lượt trên PostgreSQL thật, đúng một kết cục, không 500, không deadlock. Kết quả
 * của recommend-service và của vòng quét được gọi thẳng vào facade để hai bên thật sự chạy cùng lúc:
 * vòng quét là {@code answer(…, false)}.
 */
class PublishingRaceIntegrationTest extends PublishingTestSupport {
  private static final int ROUNDS = 50;

  private Callable<Integer> answer(String post, long version, boolean indexed) {
    return () -> {
      publishingAnswers.answer(UUID.fromString(post), version, indexed);
      return 0;
    };
  }

  private static Callable<Integer> status(Callable<HttpResponse<String>> call) {
    return () -> call.call().statusCode();
  }

  private List<Integer> race(Callable<Integer> one, Callable<Integer> other) throws Exception {
    var codes = together(List.of(one, other));
    assertThat(codes).allMatch(it -> it < 500);
    return codes;
  }

  /** Bài chia sẻ có nhắc tên đang chờ, cùng bài gốc đang hiện của nó. */
  private record Waiting(Member author, Member friend, String original, String post) {}

  private Waiting waitingShare() {
    var author = author();
    var friend = member();
    USERS.name(friend.id(), "Bình");
    USERS.befriend(author.id(), friend.id());
    var original = live(friend, "gốc", "PUBLIC");
    var request = body("chia sẻ @[1]", "PUBLIC");
    request.put("sharedPostId", original);
    request.put("mentions", List.of(Map.of("number", 1, "userId", friend.id())));
    return new Waiting(
        author, friend, original, body(create(author, request)).path("id").asString());
  }

  private int published(String post) {
    return jdbc.queryForObject(
        "select count(*) from posts where id = ?::uuid and published", Integer.class, post);
  }

  @Test
  void aResultAndTheSweepGiveExactlyOneOutcome() throws Exception {
    long deadlocks = deadlocks();
    int live = 0;
    for (int i = 0; i < ROUNDS; i++) {
      var it = waitingShare();
      race(answer(it.post(), 1, true), answer(it.post(), 1, false));
      int shown = published(it.post());
      live += shown;
      assertThat(state(it.post())).isEqualTo(shown == 1 ? null : "NEW/FAILED");
      assertThat(sends(it.author())).isEqualTo(shown);
      assertThat(column(it.original(), "share_count")).isEqualTo(shown);
      assertThat(column(it.post(), "index_version")).isEqualTo(2);
    }
    assertThat(deadlocks()).isEqualTo(deadlocks);
    assertThat(live).isBetween(0, ROUNDS);
  }

  @Test
  void aRepeatedResultChangesNothing() throws Exception {
    for (int i = 0; i < ROUNDS; i++) {
      var it = waitingShare();
      race(answer(it.post(), 1, true), answer(it.post(), 1, true));
      assertThat(column(it.original(), "share_count")).isEqualTo(1);
      assertThat(column(it.post(), "index_version")).isEqualTo(2);
      assertThat(events("post.mentioned", it.post())).hasSize(1);
    }
  }

  @Test
  void twoRetriesGiveOnePostAndOneTurn() throws Exception {
    for (int i = 0; i < ROUNDS; i++) {
      var me = author();
      var post = created(me, "lại #r" + i, "PUBLIC");
      publishingAnswers.answer(UUID.fromString(post), 1, false);
      var codes = race(status(() -> retry(me, post)), status(() -> retry(me, post)));
      assertThat(codes).containsExactly(200, 200);
      assertThat(state(post)).isEqualTo("NEW/WAITING");
      assertThat(sends(me)).isEqualTo(1);
      assertThat(column(post, "index_version")).isEqualTo(3);
    }
  }

  @Test
  void deletingWinsOverRetryingAndOverTheResult() throws Exception {
    long deadlocks = deadlocks();
    for (int i = 0; i < ROUNDS; i++) {
      var me = author();
      var failed = created(me, "xoá #x" + i, "PUBLIC");
      publishingAnswers.answer(UUID.fromString(failed), 1, false);
      var codes = race(status(() -> retry(me, failed)), status(() -> deletePost(me, failed)));
      assertThat(codes.get(0)).isIn(200, 404);
      assertThat(codes.get(1)).isEqualTo(204);
      assertThat(postRow(failed)).isNull();
      assertThat(state(failed)).isNull();

      var it = waitingShare();
      var deleted =
          race(answer(it.post(), 1, true), status(() -> deletePost(it.author(), it.post())));
      assertThat(deleted.get(1)).isEqualTo(204);
      assertThat(postRow(it.post())).isNull();
      assertThat(column(it.original(), "share_count")).isZero();
    }
    assertThat(deadlocks()).isEqualTo(deadlocks);
  }

  @Test
  void twoMachinesEditingKeepOneDraft() throws Exception {
    var me = author();
    for (int i = 0; i < ROUNDS; i++) {
      var writer = me;
      var post = live(writer, "cũ " + i, "PUBLIC");
      var codes =
          race(
              status(() -> edit(writer, post, change(1, "máy một", "PUBLIC"))),
              status(() -> edit(writer, post, change(1, "máy hai", "PUBLIC"))));
      assertThat(codes).containsExactlyInAnyOrder(200, 409);
      assertThat(state(post)).isEqualTo("EDIT/WAITING");
      if (i % 40 == 39) {
        me = author();
      }
    }
  }

  @Test
  void narrowingDuringTheResultStaysNarrow() throws Exception {
    long deadlocks = deadlocks();
    for (int i = 0; i < ROUNDS; i++) {
      var me = author();
      var post = live(me, "cũ", "PUBLIC");
      edited(me, post, change(1, "mới", "PUBLIC"));
      var codes =
          race(
              answer(post, versionWaiting(post), true),
              status(() -> narrow(me, post, "ONLY_ME")));
      assertThat(codes.get(1)).isEqualTo(200);
      var seen = seen(me, post);
      assertThat(seen.path("visibility").asString()).isEqualTo("ONLY_ME");
      assertThat(seen.path("text").asString()).isEqualTo("mới");
      assertThat(state(post)).isNull();
    }
    assertThat(deadlocks()).isEqualTo(deadlocks);
  }

  @Test
  void reactionsAndCommentsKeepTheirCountsWhenTheDraftIsApplied() throws Exception {
    long deadlocks = deadlocks();
    for (int i = 0; i < ROUNDS; i++) {
      var me = author();
      var other = member();
      USERS.name(other.id(), "Lạ");
      var post = live(me, "cũ", "PUBLIC");
      edited(me, post, change(1, "mới", "PUBLIC"));
      var version = versionWaiting(post);
      var codes =
          together(
              List.of(
                  answer(post, version, true),
                  status(() -> react(other, post)),
                  status(() -> comment(other, post))));
      assertThat(codes).containsExactly(0, 200, 201);
      var seen = seen(me, post);
      assertThat(seen.path("text").asString()).isEqualTo("mới");
      assertThat(seen.path("reactions").path("total").asInt()).isEqualTo(1);
      assertThat(seen.path("commentCount").asInt()).isEqualTo(1);
    }
    assertThat(deadlocks()).isEqualTo(deadlocks);
  }

  @Test
  void cancellingWhilePublishingTheFiftiethCountsEveryTurnOnce() throws Exception {
    long deadlocks = deadlocks();
    for (int i = 0; i < ROUNDS; i++) {
      var me = author();
      var post = created(me, "bài chờ", "PUBLIC");
      jdbc.update(
          "insert into post_sends (author_id, sent_at)"
              + " select ?, ?::timestamptz from generate_series(1, 49)",
          me.id(),
          CLOCK.instant().toString());
      var codes =
          race(answer(post, 1, false), status(() -> create(me, body("bài mới", "PUBLIC"))));
      assertThat(codes.get(1)).isIn(201, 429);
      assertThat(sends(me)).isEqualTo(codes.get(1) == 201 ? 50 : 49);
    }
    assertThat(deadlocks()).isEqualTo(deadlocks);
  }
}
