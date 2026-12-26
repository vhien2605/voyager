package vt.voyager.messaging_service.adapter;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;
import java.util.Date;
import java.time.Instant;
import java.time.Duration;
import org.bson.conversions.Bson;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;

/** TC-017 phần file: thu hồi, hai tin một file, job hằng giờ và kết quả. */
class AttachmentRaceIntegrationTest extends AttachmentTestSupport {
  private static final int ROUNDS = 50;

  @Autowired ApplicationContext context;

  private record Sent(Chat chat, String file) {}

  private Sent oneProcessing() {
    var chat = chat();
    var file = uploaded(chat.a(), chat.id(), 1).getFirst();
    assertThat(sendFiles(chat.a(), chat.id(), null, List.of(file)).statusCode()).isEqualTo(201);
    return new Sent(chat, file);
  }

  private void cleanUp() {
    ReflectionTestUtils.invokeMethod(context.getBean("attachmentCleanupJob"), "run");
  }

  /** Như đã chờ 25 giờ mà chưa có kết quả. */
  private void makeStale(String file) {
    collection("attachments")
        .updateOne(
            Filters.eq("_id", uuid(file)),
            Updates.combine(
                Updates.set("requestedAt", Date.from(Instant.now().minus(Duration.ofHours(26)))),
                Updates.set(
                    "processingStartedAt",
                    Date.from(Instant.now().minus(Duration.ofHours(25))))));
  }

  @Test
  void recallAndResultTogetherLeaveNoPictureBehind() throws Exception {
    int resultFirst = 0;
    for (int round = 0; round < ROUNDS; round++) {
      var sent = oneProcessing();
      var chat = sent.chat();
      var asset = UUID.randomUUID();
      var event = UUID.randomUUID();
      // Lệch -20 đến 25 ms: số âm là kết quả đi sau, để cả hai thứ tự đều xảy ra.
      long delay = (round % 10 - 4) * 5L;

      var answers =
          together(
              List.<Callable<Integer>>of(
                  () -> {
                    pause(Math.max(0, delay));
                    return recall(chat.a(), chat.id(), 1).statusCode();
                  },
                  () -> {
                    pause(Math.max(0, -delay));
                    ready(event, sent.file(), asset);
                    return 204;
                  }));

      assertThat(answers).as("vòng " + round).containsExactly(204, 204);
      awaitHandled(event);
      awaitOutbox();
      await(() -> deletions(asset) >= 1);
      assertThat(deletions(asset)).as("vòng " + round).isEqualTo(1);
      assertThat(row(sent.file())).isNull();
      var message = body(message(chat.b(), chat.id(), 1));
      assertThat(message.path("recalled").asBoolean()).isTrue();
      assertThat(message.path("attachments")).isEmpty();
      // Kết quả tới trước thì có thêm một lần báo đổi.
      resultFirst += changes(chat.id(), 1) == 2 ? 1 : 0;
    }
    System.out.println("Kết quả ghi trước thu hồi: " + resultFirst + "/" + ROUNDS + " vòng");
    assertThat(resultFirst).isBetween(1, ROUNDS - 1);
  }

  @Test
  void twoMessagesCannotTakeTheSameFile() throws Exception {
    var chat = chat();
    for (int round = 0; round < ROUNDS; round++) {
      // Giới hạn 60 tin một phút: mỗi vòng sang một phút mới.
      CLOCK.advance(java.time.Duration.ofSeconds(61));
      var file = uploaded(chat.a(), chat.id(), 1);

      var answers =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> sendFiles(chat.a(), chat.id(), "một", file),
                  () -> sendFiles(chat.a(), chat.id(), "hai", file)));

      assertThat(answers)
          .as("vòng " + round)
          .extracting(HttpResponse::statusCode)
          .containsExactlyInAnyOrder(201, 400);
    }
    assertThat(count("messages", chat.id())).isEqualTo(ROUNDS);
    assertThat(count("message_attachments", chat.id())).isEqualTo(ROUNDS);
    assertThat(
            number(conversation(chat.id()), "lastSeq"))
        .isEqualTo((long) ROUNDS);
  }

  @Test
  void jobAndResultTogetherEndInOneStateOnly() throws Exception {
    int failed = 0;
    for (int round = 0; round < ROUNDS; round++) {
      var sent = oneProcessing();
      var chat = sent.chat();
      makeStale(sent.file());
      var asset = UUID.randomUUID();
      var event = UUID.randomUUID();
      // Lệch -40 đến 50 ms: số âm là job đi sau, số dương là kết quả đi sau.
      long delay = (round % 10 - 4) * 10L;

      together(
          List.<Callable<Integer>>of(
              () -> {
                pause(Math.max(0, -delay));
                cleanUp();
                return 1;
              },
              () -> {
                pause(Math.max(0, delay));
                ready(event, sent.file(), asset);
                return 1;
              }));

      awaitHandled(event);
      awaitOutbox();
      var status = row(sent.file()).get("status");
      assertThat(status).as("vòng " + round).isIn("READY", "FAILED");
      if (status.equals("FAILED")) {
        failed++;
        await(() -> deletions(asset) >= 1);
      }
      assertThat(deletions(asset)).isEqualTo(status.equals("FAILED") ? 1 : 0);
      assertThat(changes(chat.id(), 1)).as("vòng " + round).isEqualTo(1);
    }
    System.out.println("Job ghi trước kết quả: " + failed + "/" + ROUNDS + " vòng");
    assertThat(failed).isBetween(1, ROUNDS - 1);
  }

  // Các ca dưới không nhờ may rủi: giữ một thay đổi chưa commit, cho bên kia chạy vào, rồi commit.

  private interface Change {
    void apply(Held holder);
  }

  private void whileHolding(Change change, Runnable other, boolean otherWaits) throws Exception {
    try (var holder = new Held()) {
      change.apply(holder);
      long before = conflicts();
      var running = CompletableFuture.runAsync(other);
      if (otherWaits) {
        awaitConflict(before);
      } else {
        // Không biết trước bên kia có đụng hay không: cho nó tới được document đang bị giữ.
        pause(700);
      }
      holder.commit();
      running.get(10, TimeUnit.SECONDS);
    }
  }

  private static Bson makeReady(UUID asset) {
    return Updates.combine(
        Updates.set("status", "READY"),
        Updates.set("assetId", asset),
        Updates.set("width", 1),
        Updates.set("height", 1),
        Updates.inc("rev", 1L));
  }

  @Test
  void aRecallWaitingForAResultStillAsksToDeleteItsAsset() throws Exception {
    var sent = oneProcessing();
    var asset = UUID.randomUUID();

    whileHolding(
        holder ->
            holder.update("attachments", Filters.eq("_id", uuid(sent.file())), makeReady(asset)),
        () ->
            assertThat(recall(sent.chat().a(), sent.chat().id(), 1).statusCode()).isEqualTo(204),
        true);

    awaitOutbox();
    await(() -> deletions(asset) == 1);
    assertThat(row(sent.file())).isNull();
  }

  @Test
  void aResultWaitingForARecallAsksToDeleteTheAsset() throws Exception {
    var sent = oneProcessing();
    var asset = UUID.randomUUID();
    var event = UUID.randomUUID();

    whileHolding(
        holder -> holder.delete("attachments", Filters.eq("_id", uuid(sent.file()))),
        () -> {
          ready(event, sent.file(), asset);
          awaitHandled(event);
        },
        true);

    awaitOutbox();
    await(() -> deletions(asset) == 1);
    assertThat(changes(sent.chat().id(), 1)).isZero();
  }

  @Test
  void theJobLeavesAFileWhoseResultIsBeingWritten() throws Exception {
    var sent = oneProcessing();
    makeStale(sent.file());

    whileHolding(
        holder ->
            holder.update(
                "attachments",
                Filters.eq("_id", uuid(sent.file())),
                makeReady(UUID.randomUUID())),
        this::cleanUp,
        false);

    awaitOutbox();
    assertThat(row(sent.file()).get("status")).isEqualTo("READY");
    assertThat(changes(sent.chat().id(), 1)).isZero();
  }

  @Test
  void aResultWaitingForTheJobIsThrownAway() throws Exception {
    var sent = oneProcessing();
    var asset = UUID.randomUUID();
    var event = UUID.randomUUID();

    whileHolding(
        holder ->
            holder.update(
                "attachments",
                Filters.eq("_id", uuid(sent.file())),
                Updates.combine(
                    Updates.set("status", "FAILED"),
                    Updates.set("error", "PROCESSING_FAILED"),
                    Updates.inc("rev", 1L))),
        () -> {
          ready(event, sent.file(), asset);
          awaitHandled(event);
        },
        true);

    awaitOutbox();
    await(() -> deletions(asset) == 1);
    assertThat(row(sent.file()).get("status")).isEqualTo("FAILED");
    assertThat(changes(sent.chat().id(), 1)).isZero();
  }
}
