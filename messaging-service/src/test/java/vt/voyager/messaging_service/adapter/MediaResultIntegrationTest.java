package vt.voyager.messaging_service.adapter;

import org.bson.Document;
import java.util.Date;
import java.time.Instant;
import java.util.stream.IntStream;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.JsonNode;

/** TC-024: kết quả xử lý file và job hằng giờ. FR-018, EC-007. */
class MediaResultIntegrationTest extends AttachmentTestSupport {
  @Autowired ApplicationContext context;

  private void cleanUp() {
    ReflectionTestUtils.invokeMethod(context.getBean("attachmentCleanupJob"), "run");
  }

  private List<String> sent(Chat chat, int count) {
    var ids = uploaded(chat.a(), chat.id(), count);
    assertThat(sendFiles(chat.a(), chat.id(), null, ids).statusCode()).isEqualTo(201);
    return ids;
  }

  private JsonNode files(Chat chat) {
    return body(message(chat.b(), chat.id(), 1)).path("attachments");
  }

  @Test
  void eachResultChangesItsFileOnceInAnyOrder() {
    var chat = chat();
    var ids = sent(chat, 3);
    var assets = List.of(UUID.randomUUID(), UUID.randomUUID());
    var events3 = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

    ready(events3.get(2), ids.get(2), assets.get(1));
    ready(events3.get(0), ids.get(0), assets.get(0));
    failed(events3.get(1), ids.get(1), "INVALID_FILE");
    awaitHandled(events3.toArray(UUID[]::new));
    awaitOutbox();

    var files = files(chat);
    assertThat(fileIds(body(message(chat.b(), chat.id(), 1)))).containsExactlyElementsOf(ids);
    var ready = files.get(0);
    assertThat(ready.path("status").asString()).isEqualTo("READY");
    assertThat(ready.path("width").asInt()).isEqualTo(2048);
    assertThat(ready.path("height").asInt()).isEqualTo(1536);
    assertThat(ready.path("error").isNull()).isTrue();
    var path = "http://localhost:8090/voyager-chat/" + assets.get(0) + "/";
    assertThat(ready.path("small").asString()).startsWith(path + "480.jpg?e=").contains("&s=");
    assertThat(ready.path("large").asString()).startsWith(path + "2048.jpg?e=");
    var failed = files.get(1);
    assertThat(failed.path("status").asString()).isEqualTo("FAILED");
    assertThat(failed.path("error").asString()).isEqualTo("INVALID_FILE");
    assertThat(failed.path("small").isNull()).isTrue();
    assertThat(changes(chat.id(), 1)).isEqualTo(3);

    // Lặp lại: cùng event, và event khác mang cùng kết quả.
    ready(events3.get(0), ids.get(0), assets.get(0));
    var again = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
    ready(again.get(0), ids.get(0), assets.get(0));
    failed(again.get(1), ids.get(1), "PROCESSING_FAILED");
    failed(again.get(2), ids.get(0), "INVALID_FILE");
    awaitHandled(again.toArray(UUID[]::new));
    awaitOutbox();
    assertThat(changes(chat.id(), 1)).isEqualTo(3);
    assertThat(media("media.delete.requested")).isEmpty();
    assertThat(files(chat).get(1).path("error").asString()).isEqualTo("INVALID_FILE");
    assertThat(files(chat).get(0).path("status").asString()).isEqualTo("READY");
  }

  @Test
  void aPictureNobodyCanUseIsAskedToBeDeleted() {
    var chat = chat();
    var ids = sent(chat, 1);
    var unknown = UUID.randomUUID();
    var afterFailure = UUID.randomUUID();
    var one = UUID.randomUUID();
    var two = UUID.randomUUID();
    var three = UUID.randomUUID();
    var four = UUID.randomUUID();

    ready(one, UUID.randomUUID().toString(), unknown);
    failed(two, UUID.randomUUID().toString(), "INVALID_FILE");
    failed(three, ids.getFirst(), "TOO_MANY_PIXELS");
    // Consumer chạy nhiều luồng: chờ kết quả lỗi ghi xong thì kết quả sau mới chắc là tới sau.
    awaitHandled(three);
    ready(four, ids.getFirst(), afterFailure);
    awaitHandled(one, two, three, four);
    awaitOutbox();

    assertThat(deletions(unknown)).isEqualTo(1);
    assertThat(deletions(afterFailure)).isEqualTo(1);
    assertThat(media("media.delete.requested")).hasSize(2);
    assertThat(files(chat).get(0).path("error").asString()).isEqualTo("TOO_MANY_PIXELS");
    assertThat(changes(chat.id(), 1)).isEqualTo(1);

    // Event lặp của kết quả lạ cũng không xin xoá lần hai.
    ready(one, UUID.randomUUID().toString(), unknown);
    var marker = UUID.randomUUID();
    failed(marker, UUID.randomUUID().toString(), "INVALID_FILE");
    awaitHandled(marker);
    awaitOutbox();
    assertThat(deletions(unknown)).isEqualTo(1);
  }

  @Test
  void afterADayWithoutResultTheFileFailsAndALateResultIsThrownAway() {
    var chat = chat();
    var ids = sent(chat, 2);
    var abandoned = asked(chat.a(), chat.id(), 1).getFirst();

    CLOCK.advance(Duration.ofHours(24).minusMinutes(1));
    cleanUp();
    awaitOutbox();
    assertThat(row(ids.getFirst()).get("status")).isEqualTo("PROCESSING");
    assertThat(row(abandoned)).isNotNull();
    assertThat(changes(chat.id(), 1)).isZero();

    CLOCK.advance(Duration.ofMinutes(2));
    cleanUp();
    cleanUp();
    awaitOutbox();

    for (var file : files(chat)) {
      assertThat(file.path("status").asString()).isEqualTo("FAILED");
      assertThat(file.path("error").asString()).isEqualTo("PROCESSING_FAILED");
    }
    assertThat(row(abandoned)).isNull();
    // Một tin đổi một lần, dù cả hai file cùng quá hạn.
    assertThat(changes(chat.id(), 1)).isEqualTo(1);
    var asset = UUID.randomUUID();
    var late = UUID.randomUUID();
    ready(late, ids.getFirst(), asset);
    awaitHandled(late);
    awaitOutbox();
    assertThat(deletions(asset)).isEqualTo(1);
    assertThat(row(ids.getFirst()).get("status")).isEqualTo("FAILED");
    assertThat(changes(chat.id(), 1)).isEqualTo(1);
  }

  @Test
  void theJobWorksThroughMoreThanOneBatch() {
    var chat = chat();
    var old = Date.from(Instant.now().minus(Duration.ofHours(25)));
    collection("attachments")
        .insertMany(
            IntStream.range(0, 1100)
                .mapToObj(
                    i ->
                        new Document("_id", UUID.randomUUID())
                            .append("conversationId", uuid(chat.id()))
                            .append("ownerId", chat.a().id())
                            .append("kind", "IMAGE")
                            .append("status", "UPLOADING")
                            .append("objectKey", "chat/x")
                            .append("requestedAt", old)
                            .append("rev", 0L))
                .toList());

    cleanUp();

    assertThat(count("message_attachments", chat.id())).isZero();
  }

  @Test
  void aResultThatCannotBeWrittenIsTriedAgain() throws Exception {
    var chat = chat();
    var id = sent(chat, 1).getFirst();
    var event = UUID.randomUUID();
    try (var holder = hold("attachments", uuid(id))) {
      ready(event, id, UUID.randomUUID());
      // Quá 2 giây: lần đầu lỗi, message đi qua hàng chờ.
      pause(3000);
      holder.commit();
    }
    awaitHandled(event);
    assertThat(row(id).get("status")).isEqualTo("READY");
  }

  @Test
  void aBrokenEventGoesToTheDeadLetterQueue() {
    long before = ready("messaging.media-result.q.dlq");
    for (var body :
        List.of(
            "không phải json",
            "{\"eventId\":\"x\"}",
            ("{\"eventId\":\"%s\",\"type\":\"media.attachment.failed\",\"payload\":"
                    + "{\"attachmentId\":\"%s\",\"code\":\"LA_LUNG\"}}")
                .formatted(UUID.randomUUID(), UUID.randomUUID()))) {
      rabbit.send(
          "voyager.media",
          "media.attachment.failed.messaging",
          MessageBuilder.withBody(body.getBytes()).build());
    }
    await(() -> ready("messaging.media-result.q.dlq") == before + 3);
  }
}
