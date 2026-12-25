package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.community_service.application.usecase.PostRemovalUseCase;
import vt.voyager.community_service.domain.value.PostId;

/**
 * TC-007 (b, d), phần bình luận: xoá bài bằng {@code PostRemovalUseCase}, sau khi khoá dòng bài như
 * người gọi của nó.
 */
class CommentDeletionIntegrationTest extends CommentTestSupport {

  @Autowired PostRemovalUseCase removal;
  @Autowired TransactionTemplate transactions;

  private void deletePost(UUID post) {
    transactions.executeWithoutResult(
        status -> {
          removal.remove(posts.lock(new PostId(post)).orElseThrow());
        });
  }

  @Test
  void deletingThePostThroughTheApiTakesItsCommentsWithIt() {
    var a = named("An");
    var post = openPost(a);
    said(a, post, said(a, post, null, "gốc"), "trả lời");

    assertThat(call("DELETE", POSTS + "/" + post, a.token()).statusCode()).isEqualTo(204);

    assertThat(rows(post)).isZero();
  }

  @Test
  void commentsSentWhileThePostGoesLeaveNothingBehind() throws Exception {
    var a = named("An");
    var writers = IntStream.range(0, 20).mapToObj(i -> named("N" + i)).toList();
    for (int round = 0; round < 50; round++) {
      CLOCK.advance(Duration.ofSeconds(61));
      var post = openPost(a);
      var root = said(a, post, null, "gốc");
      var tasks = new ArrayList<Callable<HttpResponse<String>>>();
      for (int i = 0; i < writers.size(); i++) {
        var who = writers.get(i);
        var replyTo = i % 2 == 0 ? root : null;
        tasks.add(() -> comment(who, post, UUID.randomUUID(), replyTo, "x"));
      }
      tasks.add(
          () -> {
            deletePost(post);
            return null;
          });

      var responses = together(tasks);

      assertThat(responses.subList(0, 20))
          .allSatisfy(it -> assertThat(it.statusCode()).isIn(201, 404));
      assertThat(rows(post)).isZero();
    }
  }

  @Test
  void tenThousandCommentsGoInWellUnderASecond() {
    var a = named("An");
    var post = openPost(a);
    var root = seedTenThousand(a, post);

    long start = System.nanoTime();
    assertThat(remove(a, root).statusCode()).isEqualTo(204);
    var api = since(start);
    assertThat(commentCount(post)).isZero();
    assertThat(rows(post)).isZero();

    seedTenThousand(a, post);
    start = System.nanoTime();
    deletePost(post);
    var ofPost = since(start);

    System.out.println(
        "TIMING xoá 10.000 bình luận: xoá một nhánh qua API "
            + api.toMillis()
            + " ms, deleteOfPost cùng xoá bài "
            + ofPost.toMillis()
            + " ms");
    assertThat(rows(post)).isZero();
    assertThat(api).isLessThan(Duration.ofSeconds(1));
    assertThat(ofPost).isLessThan(Duration.ofSeconds(1));
  }

  /** Một gốc và 9.999 câu trả lời, số đếm khớp. */
  private UUID seedTenThousand(Member author, UUID post) {
    var root = UUID.randomUUID();
    jdbc.update(
        "insert into post_comments (id, post_id, author_id, client_comment_id, body, created_at,"
            + " reply_count) values (?, ?, ?, gen_random_uuid(), 'x', now(), 9999)",
        root,
        post,
        author.id());
    jdbc.update(
        "insert into post_comments (id, post_id, root_id, author_id, client_comment_id, body,"
            + " created_at) select gen_random_uuid(), ?, ?, ?, gen_random_uuid(), 'x', now()"
            + " from generate_series(1, 9999)",
        post,
        root,
        author.id());
    jdbc.update("update posts set comment_count = 10000 where id = ?", post);
    return root;
  }
}
