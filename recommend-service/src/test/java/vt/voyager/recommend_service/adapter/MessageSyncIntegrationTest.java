package vt.voyager.recommend_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageBuilder;

/** TC-012: event theo mọi thứ tự, đối chiếu cùng lúc; chỉ mục trùng khớp tin gốc. */
class MessageSyncIntegrationTest extends SearchTestSupport {

  private void settled() {
    await("chỉ mục khớp nguồn", () -> indexed().equals(liveAtSource()) && depth(QUEUE) == 0);
  }

  @Test
  void eventsMakeTheIndexFollowTheSource() {
    var chat = UUID.randomUUID();
    var first = MESSAGING.send(chat, 1, "xin chào");
    var second = MESSAGING.send(chat, 2, "tạm biệt");
    created(first);
    created(second);
    settled();
    assertThat(find("chao", chat)).containsExactly(first.id());
    assertThat(MESSAGING.authorizations).containsOnly("Bearer service-token");

    MESSAGING.recall(first);
    changed(first);
    settled();
    assertThat(find("chao", chat)).isEmpty();
    assertThat(indexed()).containsExactly(second.id());
  }

  @Test
  void repeatedReversedAndImmediatelyRecalledEventsGiveTheSameResult() {
    var chat = UUID.randomUUID();
    var kept = MESSAGING.send(chat, 1, "còn đây");
    var recalled = MESSAGING.send(chat, 2, "thu hồi ngay");
    MESSAGING.recall(recalled);
    // Thu hồi tới trước tin mới.
    changed(recalled);
    created(recalled);
    created(kept);
    created(kept);
    changed(kept);
    settled();
    assertThat(indexed()).containsExactly(kept.id());

    MESSAGING.recall(kept);
    changed(kept);
    created(kept);
    changed(kept);
    settled();
    assertThat(indexed()).isEmpty();
  }

  @Test
  void aBurstIsLookedUpInBatchesOfAtMostAHundred() {
    var chat = UUID.randomUUID();
    for (int i = 1; i <= 350; i++) {
      created(MESSAGING.send(chat, i, "đợt " + i));
    }
    settled();

    assertThat(MESSAGING.largestLookup.get()).isBetween(2, 100);
    assertThat(MESSAGING.lookups.get()).isLessThan(350);
  }

  @Test
  void aRemovedConversationNeverComesBack() {
    var gone = UUID.randomUUID();
    var kept = UUID.randomUUID();
    var a = MESSAGING.send(gone, 1, "trong nhóm");
    var b = MESSAGING.send(kept, 1, "ngoài nhóm");
    created(a);
    created(b);
    // Ngay sau đó, khi có thể chưa kịp làm mới chỉ mục.
    MESSAGING.removeConversation(gone);
    conversationRemoved(gone);
    created(a);
    settled();
    assertThat(indexed()).containsExactly(b.id());

    // Event tin mới của nhóm đã xoá tới sau cùng.
    changed(a);
    conversationRemoved(gone);
    settled();
    sync.reconcile();
    assertThat(indexed()).containsExactly(b.id());
  }

  @Test
  void aBrokenEventGoesToTheDeadLetterQueueAloneAndTheRestGoesOn() {
    var chat = UUID.randomUUID();
    var a = MESSAGING.send(chat, 1, "trước");
    var b = MESSAGING.send(chat, 2, "sau");
    created(a);
    publishRaw("chat.message.created", "không phải JSON");
    publishRaw("chat.message.created", "{\"type\":\"chat.message.created\"}");
    publish("chat.message.changed", Map.of("conversationId", "sai", "seq", 1));
    publish("chat.message.changed", Map.of("conversationId", chat.toString(), "seq", "một"));
    publish("chat.message.created", Map.of("conversationId", chat.toString()));
    created(b);

    settled();
    await("năm event hỏng vào DLQ", () -> depth(QUEUE + ".dlq") == 5);
  }

  @Test
  void aSourceThatIsDownOrHangsIsRetriedUntilItAnswers() {
    var chat = UUID.randomUUID();
    var a = MESSAGING.send(chat, 1, "chờ đã");
    MESSAGING.down = true;
    created(a);
    await("đã hỏi và thử lại", () -> MESSAGING.lookups.get() >= 2);
    assertThat(indexed()).isEmpty();

    MESSAGING.down = false;
    MESSAGING.delayMillis = 2_500;
    int before = MESSAGING.lookups.get();
    await("treo quá 2 giây", () -> MESSAGING.lookups.get() >= before + 2);
    assertThat(indexed()).isEmpty();

    MESSAGING.delayMillis = 0;
    settled();
    assertThat(depth(QUEUE + ".dlq")).isZero();
  }

  @Test
  void anEventThatHasFailedForTooLongGoesToTheDeadLetterQueue() {
    var a = MESSAGING.send(UUID.randomUUID(), 1, "bỏ cuộc");
    MESSAGING.down = true;
    var body =
        json.writeValueAsString(
            Map.of(
                "type",
                "chat.message.created",
                "payload",
                Map.of("conversationId", a.conversationId().toString(), "seq", a.seq())));
    long longAgo = System.currentTimeMillis() - java.time.Duration.ofMinutes(16).toMillis();
    rabbit.send(
        "",
        QUEUE,
        MessageBuilder.withBody(body.getBytes(java.nio.charset.StandardCharsets.UTF_8))
            .setHeader("x-first-failure", longAgo)
            .build());

    await("vào DLQ", () -> depth(QUEUE + ".dlq") == 1);
    assertThat(depth(QUEUE + ".retry")).isZero();
  }

  @Test
  void reconcileAloneCatchesUpWithWhatEventsMissed() {
    var chat = UUID.randomUUID();
    var gone = UUID.randomUUID();
    var a = MESSAGING.send(chat, 1, "một");
    var b = MESSAGING.send(chat, 2, "hai");
    MESSAGING.send(gone, 1, "ba");
    sync.reconcile();
    var mark = marks.find("messaging-service").orElseThrow().mark();

    MESSAGING.recall(a);
    MESSAGING.removeConversation(gone);
    MESSAGING.send(chat, 3, "bốn");
    MESSAGING.changesSince.clear();
    sync.reconcile();

    assertThat(indexed()).isEqualTo(liveAtSource()).contains(b.id()).hasSize(2);
    assertThat(MESSAGING.changesSince.getFirst())
        .isEqualTo(mark.minus(java.time.Duration.ofMinutes(10)));
  }

  @Test
  void reconcileWhileEventsArriveEndsEqualToTheSource() {
    var chats = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
    var keys = new ArrayList<FakeMessagingService.Key>();
    for (var chat : chats) {
      for (int i = 1; i <= 400; i++) {
        keys.add(MESSAGING.send(chat, i, "tin số " + i));
      }
    }
    var reconcile =
        CompletableFuture.runAsync(
            () -> {
              for (int i = 0; i < 3; i++) {
                sync.reconcile();
              }
            });
    for (int i = 0; i < keys.size(); i++) {
      var key = keys.get(i);
      if (key.conversationId().equals(chats.getFirst())) {
        continue;
      }
      if (i % 3 == 0) {
        MESSAGING.recall(key);
        changed(key);
      }
      created(key);
    }
    MESSAGING.removeConversation(chats.getFirst());
    conversationRemoved(chats.getFirst());
    reconcile.join();

    settled();
  }

  @Test
  void aFailedPassLeavesTheMarkWhereItWas() {
    var chat = UUID.randomUUID();
    for (int i = 1; i <= 600; i++) {
      MESSAGING.send(chat, i, "trang " + i);
    }
    var before = marks.find("messaging-service").orElseThrow().mark();
    MESSAGING.failFromPage = 2;

    org.assertj.core.api.Assertions.assertThatThrownBy(sync::reconcile)
        .isInstanceOf(RuntimeException.class);
    assertThat(marks.find("messaging-service").orElseThrow().mark()).isEqualTo(before);

    MESSAGING.recover();
    sync.reconcile();
    assertThat(indexed()).hasSize(600);
    assertThat(marks.find("messaging-service").orElseThrow().mark()).isAfter(before);
  }
}
