package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import vt.voyager.community_service.domain.value.PostVisibility;

/** TC-002, TC-006 (a), TC-007 (b), (c): ghi song song, 50 lần mỗi ca, xét dòng trong database. */
class PostRaceIntegrationTest extends PostTestSupport {
  private static final int ROUNDS = 50;

  private static List<Integer> statuses(List<HttpResponse<String>> responses) {
    return responses.stream().map(HttpResponse::statusCode).sorted().toList();
  }

  private UUID published(Member me) {
    return UUID.fromString(body(publish(me, "bản đầu")).path("id").asString());
  }

  @Test
  void tenSendsOfTheSamePostMakeOneRow() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      var a = named("An");
      var draft = draft(UUID.randomUUID(), "một bài", "PUBLIC");

      var responses =
          together(
              IntStream.range(0, 10)
                  .<Callable<HttpResponse<String>>>mapToObj(i -> () -> publish(a, draft))
                  .toList());

      assertThat(statuses(responses))
          .as("lần " + round)
          .containsExactly(200, 200, 200, 200, 200, 200, 200, 200, 200, 201);
      assertThat(responses.stream().map(it -> body(it).path("id").asString()).distinct())
          .hasSize(1);
      assertThat(postsOf(a)).isEqualTo(1);
      assertThat(sends(a)).isEqualTo(1);
    }
  }

  @Test
  void twoDifferentPostsAtTheFiftiethPlaceSaveExactlyOne() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      var a = named("An");
      sent(a, 49, Duration.ofHours(1));

      var responses = together(
              List.<Callable<HttpResponse<String>>>of(() -> publish(a, "tab 1"), () -> publish(a, "tab 2")));

      assertThat(statuses(responses)).as("lần " + round).containsExactly(201, 429);
      assertThat(postsOf(a)).isEqualTo(1);
      assertThat(sends(a)).isEqualTo(50);
    }
  }

  @Test
  void twoDevicesSavingTheSameVersionNeverOverwriteEachOther() throws Exception {
    var a = named("An");
    for (int round = 0; round < ROUNDS; round++) {
      var post = post(a.id(), PostVisibility.PUBLIC, false);
      posts.add(post);
      var id = post.id().value();

      var responses =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> edit(a, id, change(1, "máy 1", "PUBLIC")),
                  () -> edit(a, id, change(1, "máy 2", "FRIENDS"))));

      assertThat(statuses(responses)).as("lần " + round).containsExactly(200, 409);
      var winner = responses.stream().filter(it -> it.statusCode() == 200).findFirst().get();
      var row = jdbc.queryForMap("select body, visibility, version from posts where id = ?", id);
      assertThat(row.get("body")).isEqualTo(body(winner).path("text").asString());
      assertThat(row.get("visibility")).isEqualTo(body(winner).path("visibility").asString());
      // Thu hẹp ghi ngay, chữ đổi áp sau khi vào chỉ mục (N31): hai version.
      assertThat(row.get("version"))
          .isEqualTo(row.get("visibility").equals("FRIENDS") ? 3L : 2L);
    }
  }

  @Test
  void deletingTwiceAtOnceIsOne204AndOne404() throws Exception {
    var a = named("An");
    for (int round = 0; round < ROUNDS; round++) {
      var id = published(a);

      var responses = together(
              List.<Callable<HttpResponse<String>>>of(() -> delete(a, id), () -> delete(a, id)));

      assertThat(statuses(responses)).as("lần " + round).containsExactly(204, 404);
      assertThat(postsOf(a)).isZero();
      // Đủ 50 lần thì hết lượt đăng.
      jdbc.update("delete from post_sends where author_id = ?", a.id());
    }
  }

  @Test
  void editingWhileDeletingLeavesNothingAndNoServerError() throws Exception {
    var a = named("An");
    for (int round = 0; round < ROUNDS; round++) {
      var id = published(a);

      var responses =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> edit(a, id, change(1, "đang sửa", "PUBLIC")),
                  () -> delete(a, id),
                  () -> view(a, id)));

      assertThat(responses.get(0).statusCode()).as("lần " + round).isIn(200, 404);
      assertThat(responses.get(1).statusCode()).isEqualTo(204);
      assertThat(responses.get(2).statusCode()).isIn(200, 404);
      assertThat(postsOf(a)).isZero();
      jdbc.update("delete from post_sends where author_id = ?", a.id());
    }
  }
}
