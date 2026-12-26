package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vt.voyager.community_service.application.port.outbound.PostQueryPort;
import vt.voyager.community_service.application.usecase.PostAccessUseCase;
import vt.voyager.community_service.application.usecase.PostViewUseCase;
import vt.voyager.community_service.domain.port.ActionQuotaPort;
import vt.voyager.community_service.domain.repository.ReactionRepository;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.ActionLimit;
import vt.voyager.community_service.domain.value.PostVisibility;
import vt.voyager.community_service.domain.value.UserId;

/** TC-016 (bài) và TC-041 (cảm xúc). */
class ReactionIntegrationTest extends ReactionTestSupport {
  @Autowired ActionQuotaPort quota;
  @Autowired DataSource dataSource;
  @Autowired PostAccessUseCase access;
  @Autowired PostViewUseCase views;
  @Autowired ReactionRepository reactions;
  @Autowired PostQueryPort postQueries;

  private static List<Integer> statuses(List<HttpResponse<String>> answers) {
    return answers.stream().map(HttpResponse::statusCode).toList();
  }

  @Test
  void settingChangingAndTakingAwayAnswerWithTheTrueNumbers() {
    var a = named("An");
    var b = named("Bình");
    var post = stored(a, PostVisibility.PUBLIC);

    var none = body(unreact(b, post));
    assertThat(none.path("total").asInt(-1)).isZero();
    assertThat(revision(post)).isZero();

    var liked = react(b, post, "LIKE");
    assertThat(liked.statusCode()).isEqualTo(200);
    assertThat(body(liked).propertyNames()).containsExactlyInAnyOrder("total", "counts", "mine");
    assertThat(body(liked).path("counts").propertyNames())
        .containsExactly("LIKE", "LOVE", "HAHA", "WOW", "SAD", "ANGRY");
    assertThat(body(liked).path("total").asInt()).isEqualTo(1);
    assertThat(body(liked).path("counts").path("LIKE").asInt()).isEqualTo(1);
    assertThat(body(liked).path("mine").asString()).isEqualTo("LIKE");
    assertThat(revision(post)).isEqualTo(1);

    assertThat(react(b, post, "LIKE").body()).isEqualTo(liked.body());
    assertThat(revision(post)).isEqualTo(1);

    for (var kind : List.of("LOVE", "HAHA", "WOW", "SAD", "ANGRY")) {
      var changed = body(react(b, post, kind));
      assertThat(changed.path("total").asInt()).as(kind).isEqualTo(1);
      assertThat(changed.path("counts").path(kind).asInt()).isEqualTo(1);
      assertThat(changed.path("mine").asString()).isEqualTo(kind);
    }
    assertThat(revision(post)).isEqualTo(6);
    assertThat(drift(post)).isEmpty();

    var seen = body(view(b, post)).path("reactions");
    assertThat(seen.path("mine").asString()).isEqualTo("ANGRY");
    assertThat(seen.path("total").asInt()).isEqualTo(1);
    assertThat(body(view(a, post)).path("reactions").path("mine").isNull()).isTrue();

    var gone = body(unreact(b, post));
    assertThat(gone.path("total").asInt(-1)).isZero();
    assertThat(gone.path("mine").isNull()).isTrue();
    assertThat(body(unreact(b, post)).path("total").asInt(-1)).isZero();
    assertThat(revision(post)).isEqualTo(7);
    assertThat(rows(post)).isZero();
  }

  @Test
  void aListOfPostsShowsMyReactionOnEachAndDeletingAPostTakesItsReactions() {
    var a = named("An");
    var b = named("Bình");
    var liked = stored(a, PostVisibility.PUBLIC);
    var loved = stored(a, PostVisibility.PUBLIC);
    var none = stored(a, PostVisibility.PUBLIC);
    react(b, liked, "LIKE");
    react(b, loved, "LOVE");
    react(a, loved, "WOW");
    var viewer = access.viewer(new UserId(b.id()), false);

    var seen = views.of(viewer, postQueries.findVisible(viewer, List.of(liked, loved, none)));

    assertThat(seen)
        .extracting(it -> it.post().id().value() + " " + it.myReaction())
        .containsExactlyInAnyOrder(liked + " LIKE", loved + " LOVE", none + " null");

    reactions.removeAllOfPost(new PostId(loved));

    assertThat(rows(loved)).isZero();
    assertThat(rows(liked)).isEqualTo(1);
  }

  @Test
  void deletingAPostThroughTheApiLeavesNoReactionOfIt() {
    var a = named("An");
    var gone = stored(a, PostVisibility.PUBLIC);
    var kept = stored(a, PostVisibility.PUBLIC);
    react(named("Bình"), gone, "LIKE");
    react(a, gone, "LOVE");
    react(a, kept, "WOW");

    assertThat(call("DELETE", POSTS + "/" + gone, a.token()).statusCode()).isEqualTo(204);

    assertThat(rows(gone)).isZero();
    assertThat(rows(kept)).isEqualTo(1);
  }

  @Test
  void theViewingRightComesBeforeTheKindAndAReaderOnlyCannotReact() {
    var a = named("An");
    var b = named("Bình");
    var post = stored(a, PostVisibility.PUBLIC);
    var moderator = moderator();
    USERS.block(a.id(), moderator.id());

    for (var body : List.of("{\"kind\":\"BOO\"}", "{\"kind\":\"like\"}", "{}")) {
      var refused = send("PUT", reactionPath(post), b.token(), body);
      assertThat(refused.statusCode()).as(body).isEqualTo(400);
      assertThat(body(refused).path("field").asString()).isEqualTo("kind");
      var unknown = send("PUT", reactionPath(UUID.randomUUID()), b.token(), body);
      assertThat(code(unknown)).isEqualTo("POST_UNAVAILABLE");
      var readOnly = send("PUT", reactionPath(post), moderator.token(), body);
      assertThat(code(readOnly)).isEqualTo("POST_UNAVAILABLE");
    }
    assertThat(view(moderator, post).statusCode()).isEqualTo(200);
    assertThat(react(moderator, post, "LIKE").statusCode()).isEqualTo(404);
    assertThat(unreact(moderator, post).statusCode()).isEqualTo(404);
    assertThat(rows(post)).isZero();
  }

  @Test
  void twoDevicesOfOnePersonLeaveOneReaction() throws Exception {
    var a = named("An");
    var b = named("Bình");
    for (int round = 0; round < 50; round++) {
      var post = stored(a, PostVisibility.PUBLIC);

      var answers =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> react(b, post, "LOVE"), () -> react(b, post, "HAHA")));

      assertThat(statuses(answers)).as("vòng " + round).containsOnly(200);
      assertThat(rows(post)).as("vòng " + round).isEqualTo(1);
      assertThat(counted(post)).as("vòng " + round).isEqualTo(1);
      assertThat(drift(post)).as("vòng " + round).isEmpty();
      CLOCK.advance(java.time.Duration.ofSeconds(2));
    }
  }

  @Test
  void settingAndTakingAwayAtOnceKeepTheTotalEqualToTheRows() throws Exception {
    var a = named("An");
    var b = named("Bình");
    for (int round = 0; round < 50; round++) {
      CLOCK.advance(java.time.Duration.ofSeconds(61));
      var post = stored(a, PostVisibility.PUBLIC);
      react(b, post, "LIKE");

      var answers =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> react(b, post, "LOVE"), () -> unreact(b, post)));

      assertThat(statuses(answers)).as("vòng " + round).containsOnly(200);
      assertThat(counted(post)).as("vòng " + round).isEqualTo(rows(post));
      assertThat(drift(post)).as("vòng " + round).isEmpty();
    }
  }

  @Test
  void nothingIsStoredAfterThePostBecameOnlyMine() throws Exception {
    var a = named("An");
    var b = named("Lạ");
    for (int round = 0; round < 50; round++) {
      CLOCK.advance(java.time.Duration.ofSeconds(2));
      var post = stored(a, PostVisibility.PUBLIC);
      int delay = round % 10;

      var answers =
          together(
              List.<Callable<Object>>of(
                  () -> react(b, post, "LOVE"),
                  () -> {
                    pause(delay);
                    // Số tim đúng lúc đổi mức xem: sau đó không được thêm gì.
                    return jdbc.queryForObject(
                        "update posts set visibility = 'ONLY_ME' where id = ?"
                            + " returning love_count",
                        Long.class,
                        post);
                  }));

      var seen = (Long) answers.get(1);
      assertThat(rows(post)).as("vòng " + round).isEqualTo(seen);
      assertThat(counted(post)).as("vòng " + round).isEqualTo(seen);
      var status = ((HttpResponse<?>) answers.get(0)).statusCode();
      assertThat(status).as("vòng " + round).isEqualTo(seen == 1 ? 200 : 404);
    }
  }

  @Test
  void theRightIsCheckedAgainUnderTheLockAndTheAttemptStillCounts()
      throws SQLException, InterruptedException, ExecutionException, TimeoutException {
    var a = named("An");
    var b = named("Lạ");
    var post = stored(a, PostVisibility.PUBLIC);
    CompletableFuture<HttpResponse<String>> answer;

    try (var connection = dataSource.getConnection()) {
      connection.setAutoCommit(false);
      try (var change =
          connection.prepareStatement("update posts set visibility = 'ONLY_ME' where id = ?")) {
        change.setObject(1, post);
        change.executeUpdate();
      }
      answer = CompletableFuture.supplyAsync(() -> react(b, post, "LOVE"));
      // Request đã qua cửa đầu (còn thấy Công khai) và đang chờ khoá dòng bài.
      await(
          () ->
              jdbc.queryForObject(
                      "select count(*) from pg_stat_activity where wait_event_type = 'Lock'",
                      Long.class)
                  > 0);
      connection.commit();
      connection.setAutoCommit(true);
    }

    var refused = answer.get(10, TimeUnit.SECONDS);
    assertThat(refused.statusCode()).isEqualTo(404);
    assertThat(code(refused)).isEqualTo("POST_UNAVAILABLE");
    assertThat(rows(post)).isZero();
    assertThat(redis.opsForZSet().zCard("community:reaction-quota:" + b.id())).isEqualTo(1);
  }

  @Test
  void theSixtyFirstActionInAMinuteWaits() {
    var a = named("An");
    var b = named("Bình");
    var post = stored(a, PostVisibility.PUBLIC);
    var start = Instant.parse("2026-12-25T00:00:00Z");
    CLOCK.pin(start);

    for (int i = 0; i < 20; i++) {
      assertThat(react(b, post, "LIKE").statusCode()).isEqualTo(200);
      assertThat(react(b, post, "LIKE").statusCode()).isEqualTo(200);
      assertThat(unreact(b, post).statusCode()).isEqualTo(200);
    }
    var refused = react(b, post, "LOVE");

    assertThat(refused.statusCode()).isEqualTo(429);
    assertThat(code(refused)).isEqualTo("REACTION_LIMIT");
    assertThat(body(refused).path("retryAt").asString())
        .isEqualTo(start.plusSeconds(60).toString());
    assertThat(unreact(b, post).statusCode()).isEqualTo(429);
    assertThat(rows(post)).isZero();
    CLOCK.pin(start.plusSeconds(61));
    assertThat(react(b, post, "LOVE").statusCode()).isEqualTo(200);
  }

  @Test
  void exactlyFiveOfTenAtOnceGetInAfterFiftyFive() throws Exception {
    var a = named("An");
    for (int round = 0; round < 50; round++) {
      var b = member();
      var tasks = new ArrayList<Callable<HttpResponse<String>>>();
      var ids = new ArrayList<UUID>();
      for (int i = 0; i < 10; i++) {
        var post = stored(a, PostVisibility.PUBLIC);
        ids.add(post);
        tasks.add(() -> react(b, post, "LIKE"));
      }
      for (int i = 0; i < 55; i++) {
        quota.take(ActionLimit.REACTION, new UserId(b.id()), CLOCK.instant());
      }

      var answers = together(tasks);

      assertThat(statuses(answers))
          .as("vòng " + round)
          .filteredOn(it -> it == 200)
          .hasSize(5);
      assertThat(answers)
          .filteredOn(it -> it.statusCode() != 200)
          .allMatch(it -> it.statusCode() == 429 && it.body().contains("REACTION_LIMIT"));
      assertThat(ids.stream().mapToLong(this::rows).sum()).as("vòng " + round).isEqualTo(5);
    }
  }
}
