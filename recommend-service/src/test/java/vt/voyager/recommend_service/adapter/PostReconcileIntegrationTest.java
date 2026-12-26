package vt.voyager.recommend_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageBuilder;

/** TC-010: tự khớp và dựng lại. */
class PostReconcileIntegrationTest extends PostTestSupport {

  private void mark(String id, Duration ago) throws IOException {
    elasticsearch.index(
        i ->
            i.index("sync-marks")
                .id(id)
                .document(Map.of("mark", Instant.now().minus(ago).toEpochMilli())));
  }

  private void addAll(int count) {
    for (int i = 0; i < count; i++) {
      COMMUNITY.add(new FakeCommunityService.Post().text("bài số " + i));
    }
  }

  @Test
  void aFullReadCopiesEveryPageAndRemovesCopiesWithoutASource() {
    addAll(501);
    reread();
    assertThat(copies()).isEqualTo(501);
    assertThat(COMMUNITY.pages.get()).isEqualTo(2);

    var gone = COMMUNITY.posts.keySet().iterator().next();
    COMMUNITY.posts.remove(gone);
    var changed = COMMUNITY.posts.values().iterator().next();
    changed.version = 2;
    changed.text = "sửa lúc ngừng";
    reread();

    assertThat(copies()).isEqualTo(500);
    assertThat(peopleOf(gone)).isEqualTo(-1);
    assertThat(found("ngung")).containsExactly(changed.id);
  }

  @Test
  void thePurgeLeavesNoDeletedCopyInTheFiles() {
    addAll(3);
    reread();
    COMMUNITY.posts.keySet().stream().limit(2).toList().forEach(COMMUNITY.posts::remove);
    reread();

    assertThat(postSync.purgeDeleted()).isZero();
  }

  @Test
  void aFullReadIsDueEverySixHoursOrAfterFifteenMinutesDownOnly() throws IOException {
    addAll(1);
    assertThat(postSync.reconcile()).as("mới đọc xong").isZero();

    mark("community-service", Duration.ofHours(5));
    mark("community-service.seen", Duration.ofMinutes(10));
    assertThat(postSync.reconcile()).as("chưa tới hạn").isZero();

    mark("community-service.seen", Duration.ofMinutes(16));
    assertThat(postSync.reconcile()).as("vừa ngừng quá 15 phút").isEqualTo(1);
    assertThat(postSync.reconcile()).isZero();

    mark("community-service", Duration.ofHours(7));
    assertThat(postSync.reconcile()).as("quá 6 giờ").isEqualTo(1);
  }

  @Test
  void aFailedReadDeletesNothingAndIsTriedAgain() throws IOException {
    addAll(501);
    reread();
    COMMUNITY.posts.keySet().stream().limit(2).toList().forEach(COMMUNITY.posts::remove);
    mark("community-service", Duration.ofHours(7));
    COMMUNITY.pages.set(0);
    COMMUNITY.failFromPage = 1;

    assertThatThrownBy(postSync::reconcile).isInstanceOf(RuntimeException.class);
    assertThat(copies()).isEqualTo(501);
    // Đã có chỉ mục và mốc: tìm vẫn trả lời.
    assertThat(found("bai")).hasSize(100);

    COMMUNITY.failFromPage = 0;
    postSync.reconcile();
    assertThat(copies()).isEqualTo(499);
  }

  @Test
  void whileTheIndexIsBuiltFromNothingSearchIsUnavailable() throws IOException {
    addAll(3);
    elasticsearch.indices().delete(d -> d.index("posts-v1"));
    COMMUNITY.failFromPage = 1;
    assertThatThrownBy(postSync::reconcile).isInstanceOf(RuntimeException.class);

    var response =
        call("search/posts", TestKeys.token(SEARCH_SCOPE), searchRequest(UUID.randomUUID(), "bai"));
    assertThat(response.statusCode()).isEqualTo(503);

    COMMUNITY.failFromPage = 0;
    postSync.reconcile();
    assertThat(found("bai")).hasSize(3);
  }

  @Test
  void anEventThatRanOutOfRetriesGoesToTheDeadLetterQueueAndAsksForAFullRead() {
    addAll(1);
    COMMUNITY.down = true;
    var body =
        json.writeValueAsString(
            Map.of(
                "type",
                "post.reaction.changed",
                "payload",
                Map.of("postId", UUID.randomUUID().toString())));
    rabbit.send(
        "",
        POSTS,
        MessageBuilder.withBody(body.getBytes(StandardCharsets.UTF_8))
            .setHeader(
                "x-first-failure", System.currentTimeMillis() - Duration.ofMinutes(16).toMillis())
            .build());
    await("vào hàng lỗi", () -> depth(POSTS + ".dlq") == 1);
    COMMUNITY.down = false;

    assertThat(postSync.reconcile()).isEqualTo(1);
  }
}
