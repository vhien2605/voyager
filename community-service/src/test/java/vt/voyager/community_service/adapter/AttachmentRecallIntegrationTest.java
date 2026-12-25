package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** TC-016 cho file: thu hồi xoá thật. FR-013. */
class AttachmentRecallIntegrationTest extends AttachmentTestSupport {

  @Test
  void aRecallTakesTheFilesAwayAndAsksOnceForEveryAsset() throws Exception {
    var chat = chat();
    var secret = UUID.randomUUID().toString().replace("-", "");
    var ids = uploaded(chat.a(), chat.id(), 2);
    assertThat(sendFiles(chat.a(), chat.id(), secret, ids).statusCode()).isEqualTo(201);
    var assets = List.of(UUID.randomUUID(), UUID.randomUUID());
    var handled = List.of(UUID.randomUUID(), UUID.randomUUID());
    ready(handled.get(0), ids.get(0), assets.get(0));
    ready(handled.get(1), ids.get(1), assets.get(1));
    awaitHandled(handled.toArray(UUID[]::new));
    reply(chat.b(), chat.id(), "đẹp", 1);
    assertThat(body(gallery(chat.b(), chat.id(), "")).path("items")).hasSize(2);

    var refused = recall(chat.b(), chat.id(), 1);
    assertThat(refused.statusCode()).isEqualTo(403);
    assertThat(code(refused)).isEqualTo("NOT_MESSAGE_SENDER");
    assertThat(recall(member(), chat.id(), 1).statusCode()).isEqualTo(404);
    assertThat(recall(chat.a(), chat.id(), 1).statusCode()).isEqualTo(204);
    assertThat(recall(chat.a(), chat.id(), 1).statusCode()).isEqualTo(204);
    awaitOutbox();

    assertThat(row(ids.get(0))).isNull();
    assertThat(row(ids.get(1))).isNull();
    assertThat(deletions(assets.get(0))).isEqualTo(1);
    assertThat(deletions(assets.get(1))).isEqualTo(1);
    var page = body(read(chat.b(), chat.id(), "")).path("items");
    assertThat(page.get(0).path("recalled").asBoolean()).isTrue();
    assertThat(page.get(0).path("attachments")).isEmpty();
    assertThat(page.get(1).path("replyTo").path("recalled").asBoolean()).isTrue();
    assertThat(page.get(1).path("replyTo").path("attachment").isNull()).isTrue();
    assertThat(body(gallery(chat.b(), chat.id(), "")).path("items")).isEmpty();
    var dump =
        POSTGRES.execInContainer(
            "pg_dump", "-U", POSTGRES.getUsername(), "-d", POSTGRES.getDatabaseName());
    assertThat(dump.getExitCode()).isZero();
    // Chữ và file đều không còn: chỉ inbox và outbox không mang gì của tin.
    assertThat(dump.getStdout())
        .doesNotContain(secret, "chat/" + ids.get(0), assets.get(0).toString());
  }

  @Test
  void aRecalledLastMessageShowsNoPictureInTheList() {
    var chat = chat();
    sendFiles(chat.a(), chat.id(), null, uploaded(chat.a(), chat.id(), 2));

    recall(chat.a(), chat.id(), 1);

    var last = body(list(chat.b(), "")).path("items").get(0).path("lastMessage");
    assertThat(last.path("recalled").asBoolean()).isTrue();
    assertThat(last.path("attachment").isNull()).isTrue();
    assertThat(last.path("attachments").asInt(-1)).isZero();
  }

  @Test
  void aFileStillProcessingIsCleanedWhenItsResultArrives() {
    var chat = chat();
    var id = uploaded(chat.a(), chat.id(), 1).getFirst();
    sendFiles(chat.a(), chat.id(), null, List.of(id));

    recall(chat.a(), chat.id(), 1);
    awaitOutbox();
    assertThat(media("media.delete.requested")).isEmpty();
    var asset = UUID.randomUUID();
    var event = UUID.randomUUID();
    ready(event, id, asset);
    awaitHandled(event);
    awaitOutbox();

    assertThat(deletions(asset)).isEqualTo(1);
    assertThat(changes(chat.id(), 1)).isEqualTo(1);
    assertThat(body(message(chat.b(), chat.id(), 1)).path("recalled").asBoolean()).isTrue();
  }
}
