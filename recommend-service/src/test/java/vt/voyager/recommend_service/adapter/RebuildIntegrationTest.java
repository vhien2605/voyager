package vt.voyager.recommend_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import vt.voyager.recommend_service.domain.aggregate.SyncMark;

/** TC-014: mất chỉ mục, chết giữa chừng, mốc quá cũ; trong lúc dựng thì tìm trả 503. */
class RebuildIntegrationTest extends SearchTestSupport {

  private UUID fill(int count) {
    var chat = UUID.randomUUID();
    for (int i = 1; i <= count; i++) {
      MESSAGING.send(chat, i, "dựng lại " + i);
    }
    return chat;
  }

  private void assertUnavailable(UUID chat) {
    var response = search(request("lai", 10, chat));
    assertThat(response.statusCode()).isEqualTo(503);
    assertThat(response.body()).contains("SEARCH_UNAVAILABLE");
  }

  private void deleteIndex() throws IOException {
    elasticsearch.indices().delete(d -> d.index("messages-v1"));
  }

  @Test
  void aDeletedIndexIsBuiltAgainFromTheBeginning() throws IOException {
    var chat = fill(1_100);
    sync.reconcile();
    deleteIndex();
    assertUnavailable(chat);

    // Event trong lúc chưa có chỉ mục không được tự tạo ra một chỉ mục sai cấu trúc.
    var late = MESSAGING.send(chat, 2_000, "dựng lại muộn");
    created(late);
    var recalled = MESSAGING.send(chat, 2_001, "thu hồi khi chưa có chỉ mục");
    MESSAGING.recall(recalled);
    changed(recalled);
    await("event chờ thử lại", () -> MESSAGING.lookups.get() >= 1);
    assertThat(elasticsearch.indices().exists(e -> e.index("messages")).value()).isFalse();

    MESSAGING.changesSince.clear();
    sync.reconcile();
    assertThat(MESSAGING.changesSince).hasSize(3).contains(Instant.EPOCH);
    await("đủ tin", () -> indexed().equals(liveAtSource()));
    assertThat(find("lai muon", chat)).containsExactly(late.id());
  }

  @Test
  void searchAnswers503WhileRebuildingAndACrashStartsThePassAgain() throws Exception {
    var chat = fill(1_100);
    marks.save(SyncMark.unknown("messaging-service"));
    MESSAGING.failFromPage = 2;
    assertThatThrownBy(sync::reconcile).isInstanceOf(RuntimeException.class);
    assertThat(ready()).isFalse();
    assertUnavailable(chat);

    MESSAGING.recover();
    var asked = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    MESSAGING.beforeChangesReply =
        () -> {
          asked.countDown();
          try {
            release.await(1, TimeUnit.SECONDS);
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
        };
    MESSAGING.changesSince.clear();
    var running = CompletableFuture.runAsync(sync::reconcile);
    assertThat(asked.await(10, TimeUnit.SECONDS)).isTrue();
    assertUnavailable(chat);
    release.countDown();
    MESSAGING.beforeChangesReply = () -> {};
    running.join();

    assertThat(MESSAGING.changesSince.getFirst()).isEqualTo(Instant.EPOCH);
    assertThat(ready()).isTrue();
    assertThat(indexed()).isEqualTo(liveAtSource());
    assertThat(search(request("lai", 10, chat)).statusCode()).isEqualTo(200);
  }

  @Test
  void aMarkOlderThanThirtyDaysDropsWhatTheSourceNoLongerHas() {
    var chat = UUID.randomUUID();
    var forgotten = MESSAGING.send(chat, 1, "bị quên");
    var kept = MESSAGING.send(chat, 2, "còn lại");
    sync.reconcile();
    // Xoá ở nguồn mà không còn dấu vết nào trong danh sách đã xoá.
    MESSAGING.messages.remove(forgotten);
    var old = SyncMark.unknown("messaging-service");
    old.complete(Instant.now().minus(Duration.ofDays(31)));
    marks.save(old);
    MESSAGING.changesSince.clear();

    sync.reconcile();

    assertThat(MESSAGING.changesSince.getFirst()).isEqualTo(Instant.EPOCH);
    assertThat(indexed()).containsExactly(kept.id());
  }
}
