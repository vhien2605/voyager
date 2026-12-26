package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** TC-019, TC-021 (a, b, c), TC-022: 50 vòng, khẳng định trạng thái cuối trong database. */
class CommentRaceIntegrationTest extends CommentTestSupport {
  private static final int ROUNDS = 50;

  /**
   * Ghi lại mọi bình luận được commit khi bài đã tắt bình luận. Trigger hoãn tới lúc commit và đọc
   * bản mới nhất đã commit của dòng bài.
   */
  @BeforeEach
  void watchLateComments() {
    jdbc.execute("create table if not exists late_comments (id uuid)");
    jdbc.execute(
        "create or replace function note_late_comment() returns trigger language plpgsql as $$"
            + " begin insert into late_comments select new.id from posts"
            + " where id = new.post_id and not comments_open; return null; end $$");
    jdbc.execute(
        "create constraint trigger late_comment after insert on post_comments deferrable initially"
            + " deferred for each row execute function note_late_comment()");
  }

  @AfterEach
  void stopWatching() {
    jdbc.execute("drop trigger late_comment on post_comments");
    jdbc.execute("drop table late_comments");
  }

  @Test
  void tenRequestsWithOneClientIdMakeOneComment() throws Exception {
    var a = named("An");
    for (int round = 0; round < ROUNDS; round++) {
      var post = openPost(a);
      var me = named("Bình");
      var clientId = UUID.randomUUID();

      var responses =
          together(times(10, () -> comment(me, post, clientId, null, "một lần")));

      assertThat(statuses(responses)).containsOnly(200, 201);
      assertThat(statuses(responses).stream().filter(it -> it == 201)).hasSize(1);
      assertThat(responses.stream().map(it -> body(it).path("id").asString()).distinct())
          .hasSize(1);
      assertThat(rows(post)).isEqualTo(1);
      assertThat(commentCount(post)).isEqualTo(1);
    }
  }

  @Test
  void aReplySentWhileTheRootIsDeletedNeverStaysAlone() throws Exception {
    var a = named("An");
    var b = named("Bình");
    for (int round = 0; round < ROUNDS; round++) {
      CLOCK.advance(Duration.ofSeconds(61));
      var post = openPost(a);
      var root = said(a, post, null, "gốc");

      var responses =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> remove(a, root),
                  () -> comment(b, post, UUID.randomUUID(), root, "một"),
                  () -> comment(a, post, UUID.randomUUID(), root, "hai"),
                  () -> comment(b, post, UUID.randomUUID(), root, "ba")));

      assertThat(responses.getFirst().statusCode()).isEqualTo(204);
      assertThat(statuses(responses.subList(1, 4))).isSubsetOf(201, 404);
      assertThat(rows(post)).isZero();
      assertThat(commentCount(post)).isZero();
    }
  }

  @Test
  void theWriterAndTheAuthorDeleteTheSameRootAtOnce() throws Exception {
    var a = named("An");
    var b = named("Bình");
    for (int round = 0; round < ROUNDS; round++) {
      CLOCK.advance(Duration.ofSeconds(61));
      var post = openPost(a);
      var root = said(b, post, null, "gốc");
      for (int i = 0; i < 7; i++) {
        said(a, post, root, "x");
      }
      said(a, post, null, "ở lại");

      var responses =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> remove(a, root), () -> remove(b, root)));

      assertThat(statuses(responses)).containsExactlyInAnyOrder(204, 404);
      assertThat(rows(post)).isEqualTo(1);
      assertThat(commentCount(post)).isEqualTo(1);
    }
  }

  @Test
  void twoDevicesSaveTheSameVersion() throws Exception {
    var a = named("An");
    for (int round = 0; round < ROUNDS; round++) {
      CLOCK.advance(Duration.ofSeconds(61));
      var post = openPost(a);
      var id = said(a, post, null, "cũ");

      var responses =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> edit(a, id, 1, "máy một"), () -> edit(a, id, 1, "máy hai")));

      assertThat(statuses(responses)).containsExactlyInAnyOrder(200, 409);
      var winner = responses.stream().filter(it -> it.statusCode() == 200).findFirst().orElseThrow();
      assertThat(
              jdbc.queryForObject("select body from post_comments where id = ?", String.class, id))
          .isEqualTo(body(winner).path("text").asString());
    }
  }

  @Test
  void theRootAndAReplyAreDeletedAtOnceAndTheNumberStaysTrue() throws Exception {
    var a = named("An");
    var c = named("Chi");
    for (int round = 0; round < ROUNDS; round++) {
      CLOCK.advance(Duration.ofSeconds(61));
      var post = openPost(a);
      var root = said(a, post, null, "gốc");
      var reply = said(c, post, root, "của C");
      said(a, post, root, "ở dưới");
      var other = said(a, post, null, "khác");
      said(c, post, other, "của C");

      var responses =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> remove(a, root),
                  () -> remove(c, reply),
                  () -> comment(c, post, UUID.randomUUID(), root, "thêm")));

      assertThat(responses.get(0).statusCode()).isEqualTo(204);
      assertThat(responses.get(1).statusCode()).isIn(204, 404);
      assertThat(rows(post)).isEqualTo(2);
      assertThat(commentCount(post)).isEqualTo(2);
      assertThat(brokenBranches(post)).isZero();
    }
  }

  @Test
  void nothingIsStoredAfterCommentingIsTurnedOff() throws Exception {
    var a = named("An");
    var writers = IntStream.range(0, 20).mapToObj(i -> named("N" + i)).toList();
    var editor = named("Sửa");
    var refused = 0;
    for (int round = 0; round < ROUNDS; round++) {
      // Một phút trôi giữa các vòng, để không vướng giới hạn.
      CLOCK.advance(Duration.ofSeconds(61));
      var post = openPost(a);
      var mine = said(editor, post, null, "cũ");
      var tasks = new ArrayList<Callable<HttpResponse<String>>>();
      writers.forEach(who -> tasks.add(() -> comment(who, post, "x")));
      tasks.add(() -> edit(editor, mine, 1, "mới"));
      tasks.add(() -> commenting(a, post, false));

      var responses = together(tasks);

      assertThat(responses.getLast().statusCode()).isEqualTo(204);
      var sent = responses.subList(0, 21);
      assertThat(statuses(sent)).isSubsetOf(200, 201, 403);
      sent.stream()
          .filter(it -> it.statusCode() == 403)
          .forEach(it -> assertThat(code(it)).isEqualTo("COMMENTS_CLOSED"));
      refused += (int) sent.stream().filter(it -> it.statusCode() == 403).count();
      var stored = responses.subList(0, 20).stream().filter(it -> it.statusCode() == 201).count();
      assertThat(rows(post)).isEqualTo(stored + 1);
      assertThat(commentCount(post)).isEqualTo((int) stored + 1);
      assertThat(jdbc.queryForObject("select count(*) from late_comments", Long.class)).isZero();
    }
    // Có vòng nào lệnh tắt chen được vào giữa thì phép thử mới có nghĩa.
    assertThat(refused).isPositive();
  }

  @Test
  void aHundredPeopleCommentAtOnceAndTheNumberIsAHundred() throws Exception {
    var a = named("An");
    var post = openPost(a);
    var people = IntStream.range(0, 100).mapToObj(i -> named("N" + i)).toList();
    var times = Collections.synchronizedList(new ArrayList<Long>());

    var responses =
        together(
            people.stream()
                .<Callable<HttpResponse<String>>>map(
                    who ->
                        () -> {
                          long start = System.nanoTime();
                          var response = comment(who, post, "x");
                          times.add(since(start).toMillis());
                          return response;
                        })
                .toList());

    Collections.sort(times);
    System.out.println(
        "TIMING 100 bình luận cùng lúc: p50 " + times.get(49) + " ms, p95 " + times.get(94)
            + " ms, lâu nhất " + times.get(99) + " ms");
    assertThat(statuses(responses)).containsOnly(201);
    assertThat(rows(post)).isEqualTo(100);
    assertThat(commentCount(post)).isEqualTo(100);
  }

  private static List<Callable<HttpResponse<String>>> times(
      int count, Callable<HttpResponse<String>> task) {
    return Collections.nCopies(count, task);
  }

  private static List<Integer> statuses(List<HttpResponse<String>> responses) {
    return responses.stream().map(HttpResponse::statusCode).toList();
  }
}
