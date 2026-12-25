package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** TC-020 phần server: gửi tin kèm ảnh. FR-015. */
class AttachmentSendIntegrationTest extends AttachmentTestSupport {

  private static List<String> strings(JsonNode array) {
    var values = new ArrayList<String>();
    array.forEach(it -> values.add(it.asString()));
    return values;
  }

  @Test
  void tenFilesKeepTheChosenOrderAndAreSentToProcessing() {
    var chat = chat();
    var ids = new ArrayList<>(uploaded(chat.a(), chat.id(), 10));
    Collections.reverse(ids);
    Collections.swap(ids, 2, 7);

    var response = sendFiles(chat.a(), chat.id(), null, ids);

    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    var sent = body(response);
    assertThat(sent.path("text").asString("?")).isEmpty();
    assertThat(fileIds(sent)).containsExactlyElementsOf(ids);
    var first = sent.path("attachments").get(0);
    assertThat(first.path("kind").asString()).isEqualTo("IMAGE");
    assertThat(first.path("status").asString()).isEqualTo("PROCESSING");
    for (var field : List.of("width", "height", "durationMs", "error", "small", "large")) {
      assertThat(first.has(field)).as(field).isTrue();
      assertThat(first.path(field).isNull()).as(field).isTrue();
    }
    var seen = body(message(chat.b(), chat.id(), 1));
    assertThat(fileIds(seen)).containsExactlyElementsOf(ids);
    assertThat(fileIds(body(read(chat.b(), chat.id(), "")).path("items").get(0)))
        .containsExactlyElementsOf(ids);
    for (int i = 0; i < ids.size(); i++) {
      var row = row(ids.get(i));
      assertThat(row.get("seq")).isEqualTo(1L);
      assertThat(row.get("position")).isEqualTo(i + 1);
      assertThat(row.get("status")).isEqualTo("PROCESSING");
      assertThat(row.get("processing_started_at")).isNotNull();
    }
    awaitOutbox();
    var requests =
        media("media.attachment.image.requested").stream().map(it -> it.path("payload")).toList();
    assertThat(requests)
        .extracting(it -> it.path("attachmentId").asString())
        .containsExactlyInAnyOrderElementsOf(ids);
    for (var request : requests) {
      assertThat(request.path("ownerId").asString()).isEqualTo(chat.a().id().toString());
      assertThat(request.path("objectKey").asString())
          .isEqualTo("chat/" + request.path("attachmentId").asString());
    }
    assertThat(events.of(chat.id(), "chat.message.created")).hasSize(1);
  }

  @Test
  void textFilesOrBoth() {
    var chat = chat();

    assertThat(post(chat.a(), chat.id(), "chỉ chữ").statusCode()).isEqualTo(201);
    var blank = sendFiles(chat.a(), chat.id(), "   \n ", uploaded(chat.a(), chat.id(), 1));
    assertThat(blank.statusCode()).isEqualTo(201);
    assertThat(body(blank).path("text").asString("?")).isEmpty();
    var both = sendFiles(chat.a(), chat.id(), " ảnh đây ", uploaded(chat.a(), chat.id(), 2));
    assertThat(body(both).path("text").asString()).isEqualTo(" ảnh đây ");
    assertThat(body(both).path("attachments")).hasSize(2);
    var page = body(read(chat.b(), chat.id(), "")).path("items");
    assertThat(page.get(0).path("attachments").isArray()).isTrue();
    assertThat(page.get(0).path("attachments")).isEmpty();
    assertThat(page.get(1).path("recalled").asBoolean()).isFalse();

    // Không có file thì luật cũ: phải có chữ nhìn thấy được.
    for (var text : new String[] {null, "", "  "}) {
      var refused = sendFiles(chat.a(), chat.id(), text, List.of());
      assertThat(refused.statusCode()).as("" + text).isEqualTo(400);
      assertThat(body(refused).path("field").asString()).isEqualTo("text");
    }
    // Có file cũng không nhận chữ hỏng hoặc quá dài.
    var ids = uploaded(chat.a(), chat.id(), 1);
    for (var text : List.of("a\u0000b", "\u0000", " ".repeat(2001))) {
      var refused = sendFiles(chat.a(), chat.id(), text, ids);
      assertThat(refused.statusCode()).isEqualTo(400);
      assertThat(body(refused).path("field").asString()).isEqualTo("text");
    }
    assertThat(count("messages", chat.id())).isEqualTo(3);
  }

  @Test
  void quoteAndListSayThereIsAPicture() {
    var chat = chat();
    sendFiles(chat.a(), chat.id(), null, uploaded(chat.a(), chat.id(), 3));

    var last = body(list(chat.b(), "")).path("items").get(0).path("lastMessage");
    assertThat(last.path("attachment").asString()).isEqualTo("IMAGE");
    assertThat(last.path("attachments").asInt()).isEqualTo(3);
    assertThat(last.path("text").asString("?")).isEmpty();

    var answer = body(reply(chat.b(), chat.id(), "đẹp", 1));
    assertThat(answer.path("replyTo").path("attachment").asString()).isEqualTo("IMAGE");
    assertThat(answer.path("replyTo").path("text").asString("?")).isEmpty();

    var after = body(list(chat.b(), "")).path("items").get(0).path("lastMessage");
    assertThat(after.path("attachment").isNull()).isTrue();
    assertThat(after.path("attachments").asInt(-1)).isZero();
    var quoteOfText = body(reply(chat.a(), chat.id(), "ừ", 2)).path("replyTo");
    assertThat(quoteOfText.has("attachment")).isTrue();
    assertThat(quoteOfText.path("attachment").isNull()).isTrue();
  }

  private void assertRefused(HttpResponse<String> response) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
    assertThat(code(response)).isEqualTo("VALIDATION_FAILED");
    assertThat(body(response).path("field").asString()).isEqualTo("attachmentIds");
  }

  @Test
  void everyWrongKindOfIdGivesTheSame400AndStoresNothing() {
    var chat = chat();
    var other = chat();
    var third = friends().a();
    USERS.befriend(chat.a().id(), third.id());
    var elsewhere = body(open(chat.a(), third.id())).path("id").asString();

    var mine = uploaded(chat.a(), chat.id(), 1).getFirst();
    var theirs = uploaded(chat.b(), chat.id(), 1).getFirst();
    var theirsNotUploaded = asked(chat.b(), chat.id(), 1).getFirst();
    var otherConversation = uploaded(chat.a(), elsewhere, 1).getFirst();
    var stranger = uploaded(other.a(), other.id(), 1).getFirst();
    var used = uploaded(chat.a(), chat.id(), 1).getFirst();
    assertThat(sendFiles(chat.a(), chat.id(), null, List.of(used)).statusCode()).isEqualTo(201);
    var eleven = new ArrayList<>(uploaded(chat.a(), chat.id(), 10));
    eleven.add(mine);
    long rows = count("message_attachments", chat.id());

    var bodies = new ArrayList<String>();
    for (var bad :
        List.of(
            UUID.randomUUID().toString(),
            theirs,
            theirsNotUploaded,
            otherConversation,
            stranger,
            used)) {
      var response = sendFiles(chat.a(), chat.id(), null, List.of(mine, bad));
      assertRefused(response);
      bodies.add(response.body());
    }
    // Không nói lý do: id của người khác và id không tồn tại trả đúng cùng một thân.
    assertThat(bodies).containsOnly(bodies.getFirst());
    assertRefused(sendFiles(chat.a(), chat.id(), null, eleven));
    assertRefused(sendFiles(chat.a(), chat.id(), null, List.of(mine, mine)));
    assertRefused(sendFiles(chat.a(), chat.id(), null, Collections.singletonList(null)));

    assertThat(row(mine).get("status")).isEqualTo("UPLOADING");
    assertThat(row(theirs).get("status")).isEqualTo("UPLOADING");
    assertThat(count("messages", chat.id())).isEqualTo(1);
    assertThat(count("message_attachments", chat.id())).isEqualTo(rows);
    awaitOutbox();
    assertThat(media("media.attachment.image.requested")).hasSize(1);
    // Không hở số: lần ghi hỏng đã rollback hết.
    assertThat(body(sendFiles(chat.a(), chat.id(), null, List.of(mine))).path("seq").asLong())
        .isEqualTo(2);
  }

  @Test
  void aFileCanBeSentForOneHourOnly() {
    var chat = chat();
    var early = uploaded(chat.a(), chat.id(), 1);
    var late = uploaded(chat.a(), chat.id(), 1);

    CLOCK.advance(Duration.ofMinutes(59));
    assertThat(sendFiles(chat.a(), chat.id(), null, early).statusCode()).isEqualTo(201);
    CLOCK.advance(Duration.ofMinutes(2));
    assertRefused(sendFiles(chat.a(), chat.id(), null, late));
    assertThat(count("messages", chat.id())).isEqualTo(1);
  }

  @Test
  void aFileThatWasNotUploadedIs409WithExactlyThoseIds() {
    var chat = chat();
    var there = uploaded(chat.a(), chat.id(), 2);
    var missing = asked(chat.a(), chat.id(), 2);

    var response =
        sendFiles(
            chat.a(),
            chat.id(),
            "x",
            List.of(there.get(0), missing.get(0), there.get(1), missing.get(1)));

    assertThat(response.statusCode()).as(response.body()).isEqualTo(409);
    assertThat(code(response)).isEqualTo("UPLOAD_MISSING");
    assertThat(strings(body(response).path("attachmentIds")))
        .containsExactlyElementsOf(missing);
    assertThat(count("messages", chat.id())).isZero();
    assertThat(row(there.get(0)).get("status")).isEqualTo("UPLOADING");
  }

  @Test
  void aRepeatReturnsTheStoredMessageWithItsFilesWithoutAskingAnything() {
    var chat = chat();
    var clientId = UUID.randomUUID();
    var ids = uploaded(chat.a(), chat.id(), 2);
    var first = sendFiles(chat.a(), chat.id(), clientId, null, ids);
    assertThat(first.statusCode()).isEqualTo(201);
    var docker = RUSTFS.getDockerClient();
    docker.pauseContainerCmd(RUSTFS.getContainerId()).exec();
    try {
      for (var body : List.of(ids, List.of(UUID.randomUUID().toString()), List.<String>of())) {
        var again = sendFiles(chat.a(), chat.id(), clientId, "x", body);
        assertThat(again.statusCode()).as(again.body()).isEqualTo(200);
        assertThat(fileIds(body(again))).containsExactlyElementsOf(ids);
      }
    } finally {
      docker.unpauseContainerCmd(RUSTFS.getContainerId()).exec();
    }
    assertThat(count("messages", chat.id())).isEqualTo(1);
    awaitOutbox();
    assertThat(media("media.attachment.image.requested")).hasSize(2);
    assertThat(events.of(chat.id(), "chat.message.created")).hasSize(1);
  }

  @Test
  void rustfsNotAnsweringAtSendingIs503AndNothingIsStored() {
    var chat = chat();
    var ids = uploaded(chat.a(), chat.id(), 1);
    var docker = RUSTFS.getDockerClient();
    docker.pauseContainerCmd(RUSTFS.getContainerId()).exec();
    try {
      var response = sendFiles(chat.a(), chat.id(), null, ids);
      assertThat(response.statusCode()).isEqualTo(503);
      assertThat(code(response)).isEqualTo("DEPENDENCY_UNAVAILABLE");
      // Chữ không kèm file không cần tới kho.
      assertThat(post(chat.a(), chat.id(), "chữ").statusCode()).isEqualTo(201);
    } finally {
      docker.unpauseContainerCmd(RUSTFS.getContainerId()).exec();
    }
    assertThat(row(ids.getFirst()).get("status")).isEqualTo("UPLOADING");
    assertThat(count("messages", chat.id())).isEqualTo(1);
  }
}
