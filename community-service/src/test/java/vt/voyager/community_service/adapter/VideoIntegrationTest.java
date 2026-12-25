package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** TC-018, TC-020, TC-024, TC-040 với video. */
class VideoIntegrationTest extends VideoTestSupport {

  private void videoReady(UUID eventId, String attachment, UUID asset) {
    var envelope =
        ("{\"eventId\":\"%s\",\"type\":\"media.attachment.ready\",\"version\":1,"
                + "\"occurredAt\":\"2026-12-25T00:00:00Z\",\"payload\":"
                + "{\"attachmentId\":\"%s\",\"assetId\":\"%s\",\"width\":1280,"
                + "\"height\":720,\"durationMs\":42000}}")
            .formatted(eventId, attachment, asset);
    rabbit.send(
        "voyager.media",
        "media.attachment.ready",
        org.springframework.amqp.core.MessageBuilder.withBody(envelope.getBytes()).build());
  }

  private long sendVideo(Chat chat, String id) {
    var sent = sendFiles(chat.a(), chat.id(), null, List.of(id));
    assertThat(sent.statusCode()).as(sent.body()).isEqualTo(201);
    return body(sent).path("seq").asLong();
  }

  private JsonNode attachmentOf(Chat chat, long seq) {
    return body(message(chat.b(), chat.id(), seq)).path("attachments").get(0);
  }

  @Test
  void oneVideoGetsALinkThatLivesThirtyMinutes() {
    var chat = chat();
    for (var type : List.of("video/mp4", "video/quicktime", "video/webm")) {
      var response = requestUploads(chat.a(), chat.id(), file("VIDEO", type, HUNDRED_MIB));
      assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    }
    var before = Instant.now();
    var response = requestVideo(chat.a(), chat.id());

    var item = body(response).path("items").get(0);
    var id = item.path("attachmentId").asString();
    var url = URI.create(item.path("uploadUrl").asString());
    assertThat(url.getPath()).isEqualTo("/voyager-uploads/chat/" + id);
    assertThat(url.getQuery()).contains("X-Amz-Expires=1800", "content-length;content-type;host");
    assertThat(Instant.parse(item.path("expiresAt").asString()))
        .isBetween(before.plus(Duration.ofMinutes(30)), Instant.now().plusSeconds(1800));
    assertThat(row(id)).containsEntry("kind", "VIDEO").containsEntry("status", "UPLOADING");
    assertThat(use(id).get("sent_at")).isNull();
    assertThat(useTime(id, "requested_at"))
        .isEqualTo(((java.sql.Timestamp) row(id).get("created_at")).toInstant());

    var link = item.path("uploadUrl").asString();
    assertThat(put(link, "video/webm", PICTURE)).isEqualTo(403);
    assertThat(put(link, "video/mp4", new byte[PICTURE.length + 1])).isEqualTo(403);
    assertThat(put(link, "video/mp4", PICTURE)).isEqualTo(200);
  }

  @Test
  void videosOutsideTheBoundariesAreRefusedAndStoreNothing() {
    var chat = chat();
    var good = video(10);
    var bad =
        List.of(
            new String[] {good, good},
            new String[] {good, file("IMAGE", "image/jpeg", 10)},
            new String[] {file("IMAGE", "image/jpeg", 10), good},
            new String[] {video(HUNDRED_MIB + 1)},
            new String[] {video(0)},
            new String[] {file("VIDEO", "video/avi", 10)},
            new String[] {file("VIDEO", "image/jpeg", 10)},
            new String[] {file("IMAGE", "video/mp4", 10)});

    for (var files : bad) {
      var response = requestUploads(chat.a(), chat.id(), files);
      var what = String.join(",", files);
      assertThat(response.statusCode()).as(what).isEqualTo(400);
      assertThat(body(response).path("field").asString()).as(what).isEqualTo("files");
    }
    assertThat(count("message_attachments", chat.id())).isZero();
    assertThat(useCount(chat.a())).isZero();
  }

  @Test
  void theLimitIsTheLastThingChecked() {
    var chat = chat();
    sentUses(chat.a(), 20);

    assertThat(requestUploads(chat.a(), chat.id(), video(0)).statusCode()).isEqualTo(400);
    assertThat(requestVideo(member(), chat.id()).statusCode()).isEqualTo(404);
    USERS.block(chat.b().id(), chat.a().id());
    redis.delete(messageableKey(chat.a(), chat.b()));
    assertThat(requestVideo(chat.a(), chat.id()).statusCode()).isEqualTo(403);
    assertThat(useCount(chat.a())).isEqualTo(20);
    assertThat(count("message_attachments", chat.id())).isZero();
  }

  @Test
  void sendingAVideoAsksForItsProcessingOnTheVideoQueue() {
    var chat = chat();
    var id = uploadedVideo(chat.a(), chat.id());
    while (rabbit.receive("media.video.q") != null) {
      // Bỏ yêu cầu của các test trước.
    }

    var sent = sendFiles(chat.a(), chat.id(), "xem này", List.of(id));

    assertThat(sent.statusCode()).as(sent.body()).isEqualTo(201);
    var file = body(sent).path("attachments").get(0);
    assertThat(file.path("kind").asString()).isEqualTo("VIDEO");
    assertThat(file.path("status").asString()).isEqualTo("PROCESSING");
    assertThat(useTime(id, "sent_at"))
        .isEqualTo(Instant.parse(body(sent).path("sentAt").asString()));
    awaitOutbox();
    assertThat(media("media.attachment.image.requested")).isEmpty();
    assertThat(media("media.attachment.video.requested"))
        .singleElement()
        .satisfies(
            it -> {
              var payload = it.path("payload");
              assertThat(payload.path("attachmentId").asString()).isEqualTo(id);
              assertThat(payload.path("ownerId").asString())
                  .isEqualTo(chat.a().id().toString());
              assertThat(payload.path("objectKey").asString()).isEqualTo("chat/" + id);
            });
    var queued = rabbit.receive("media.video.q", 5000);
    assertThat(queued).isNotNull();
    assertThat(new String(queued.getBody())).contains(id);
    assertThat(rabbit.<Object>execute(c -> c.queueDeclarePassive("media.video.q.dlq")))
        .isNotNull();

    var listed = body(list(chat.b(), "")).path("items").get(0).path("lastMessage");
    assertThat(listed.path("attachment").asString()).isEqualTo("VIDEO");
    var answer = reply(chat.b(), chat.id(), "hay", body(sent).path("seq").asLong());
    assertThat(body(answer).path("replyTo").path("attachment").asString()).isEqualTo("VIDEO");
  }

  @Test
  void aMessageHoldsOneVideoAndNothingElse() {
    var chat = chat();
    var first = uploadedVideo(chat.a(), chat.id());
    var second = uploadedVideo(chat.a(), chat.id());
    var picture = uploaded(chat.a(), chat.id(), 1).getFirst();
    var notUploaded = askedVideo(chat.a(), chat.id());

    for (var ids :
        List.of(
            List.of(first, second),
            List.of(first, picture),
            List.of(picture, first),
            List.of(first, notUploaded),
            List.of(first, first))) {
      var refused = sendFiles(chat.a(), chat.id(), null, ids);
      assertThat(refused.statusCode()).as(refused.body()).isEqualTo(400);
      assertThat(body(refused).path("field").asString()).isEqualTo("attachmentIds");
    }
    var missing = sendFiles(chat.a(), chat.id(), null, List.of(notUploaded));
    assertThat(missing.statusCode()).as(missing.body()).isEqualTo(409);
    assertThat(code(missing)).isEqualTo("UPLOAD_MISSING");
    assertThat(count("messages", chat.id())).isZero();
    assertThat(useTime(first, "sent_at")).isNull();

    CLOCK.advance(Duration.ofMinutes(61));
    assertThat(sendFiles(chat.a(), chat.id(), null, List.of(first)).statusCode()).isEqualTo(400);
  }

  @Test
  void aVideoSentTwiceWithTheSameClientIdIsOneMessage() {
    var chat = chat();
    var id = uploadedVideo(chat.a(), chat.id());
    var client = UUID.randomUUID();
    var first = sendFiles(chat.a(), chat.id(), client, null, List.of(id));
    var sentAt = useTime(id, "sent_at");
    CLOCK.advance(Duration.ofMinutes(5));

    var again = sendFiles(chat.a(), chat.id(), client, null, List.of(id));

    assertThat(again.statusCode()).as(again.body()).isEqualTo(200);
    assertThat(body(again).path("seq")).isEqualTo(body(first).path("seq"));
    assertThat(useTime(id, "sent_at")).isEqualTo(sentAt);
  }

  @Test
  void aReadyVideoShowsItsPosterAndItsFile() {
    var chat = chat();
    var id = uploadedVideo(chat.a(), chat.id());
    long seq = sendVideo(chat, id);
    var asset = UUID.randomUUID();
    var event = UUID.randomUUID();

    videoReady(event, id, asset);
    awaitHandled(event);

    var file = attachmentOf(chat, seq);
    assertThat(file.path("status").asString()).isEqualTo("READY");
    assertThat(file.path("small").asString()).contains("/" + asset + "/poster.jpg?e=");
    assertThat(file.path("large").asString()).contains("/" + asset + "/720.mp4?e=");
    assertThat(file.path("width").asInt()).isEqualTo(1280);
    assertThat(file.path("height").asInt()).isEqualTo(720);
    assertThat(file.path("durationMs").asInt()).isEqualTo(42000);
    videoReady(event, id, asset);
    awaitOutbox();
    assertThat(changes(chat.id(), seq)).isEqualTo(1);
    assertThat(deletions(asset)).isZero();

    assertThat(recall(chat.a(), chat.id(), seq).statusCode()).isEqualTo(204);
    awaitOutbox();
    await(() -> deletions(asset) == 1);
    var late = UUID.randomUUID();
    var lateAsset = UUID.randomUUID();
    videoReady(late, id, lateAsset);
    awaitHandled(late);
    await(() -> deletions(lateAsset) == 1);
    assertThat(useTime(id, "sent_at")).isNotNull();
  }

  @Test
  void aVideoTooLongFailsAndStillCounts() {
    var chat = chat();
    sentUses(chat.a(), 19);
    var id = uploadedVideo(chat.a(), chat.id());
    long seq = sendVideo(chat, id);
    var event = UUID.randomUUID();

    failed(event, id, "TOO_LONG");
    awaitHandled(event);

    var file = attachmentOf(chat, seq);
    assertThat(file.path("status").asString()).isEqualTo("FAILED");
    assertThat(file.path("error").asString()).isEqualTo("TOO_LONG");
    assertThat(file.path("small").isNull()).isTrue();
    assertThat(requestVideo(chat.a(), chat.id()).statusCode()).isEqualTo(429);
  }

  @Test
  void aVideoWithoutResultForADayFailsAndTheLateResultIsThrownAway() {
    var chat = chat();
    var id = uploadedVideo(chat.a(), chat.id());
    long seq = sendVideo(chat, id);

    CLOCK.advance(Duration.ofHours(23));
    cleanUp();
    assertThat(row(id).get("status")).isEqualTo("PROCESSING");
    CLOCK.advance(Duration.ofHours(2));
    cleanUp();

    assertThat(attachmentOf(chat, seq).path("error").asString()).isEqualTo("PROCESSING_FAILED");
    assertThat(use(id)).isNull();
    var event = UUID.randomUUID();
    var asset = UUID.randomUUID();
    videoReady(event, id, asset);
    awaitHandled(event);
    await(() -> deletions(asset) == 1);
  }

  private List<String> pictures(Chat chat, int count) {
    var ids = uploaded(chat.a(), chat.id(), count);
    var sent = sendFiles(chat.a(), chat.id(), null, ids);
    assertThat(sent.statusCode()).as(sent.body()).isEqualTo(201);
    return ids;
  }

  private void allReady(List<String> ids) {
    var events = new ArrayList<UUID>();
    for (var id : ids) {
      var event = UUID.randomUUID();
      events.add(event);
      ready(event, id, UUID.randomUUID());
    }
    awaitHandled(events.toArray(UUID[]::new));
  }

  @Test
  void thePastPicturesAndTheVideoAreListedNewestFirst() {
    var chat = chat();
    var expected = new ArrayList<String>();
    for (var count : List.of(10, 10, 10, 3)) {
      var ids = pictures(chat, count);
      allReady(ids);
      expected.addAll(ids);
    }
    var recalled = pictures(chat, 2);
    allReady(recalled);
    assertThat(recall(chat.a(), chat.id(), 5).statusCode()).isEqualTo(204);
    var clip = uploadedVideo(chat.a(), chat.id());
    sendVideo(chat, clip);
    var event = UUID.randomUUID();
    videoReady(event, clip, UUID.randomUUID());
    awaitHandled(event);
    expected.add(clip);
    var broken = pictures(chat, 1);
    var failure = UUID.randomUUID();
    failed(failure, broken.getFirst(), "INVALID_FILE");
    awaitHandled(failure);
    pictures(chat, 1);

    var found = new ArrayList<JsonNode>();
    String cursor = "";
    while (cursor != null) {
      var page = body(gallery(chat.b(), chat.id(), "?size=30" + cursor));
      page.path("items").forEach(found::add);
      var next = page.path("nextCursor");
      cursor = next.isNull() ? null : "&cursor=" + next.asString();
    }

    assertThat(found).hasSize(34);
    assertThat(found.stream().map(it -> it.path("attachment").path("id").asString()))
        .containsExactlyInAnyOrderElementsOf(expected);
    var first = found.getFirst().path("attachment");
    assertThat(first.path("kind").asString()).isEqualTo("VIDEO");
    assertThat(first.path("small").asString()).contains("/poster.jpg?e=");
    assertThat(found.stream().map(it -> it.path("seq").asLong()))
        .isSortedAccordingTo(java.util.Comparator.reverseOrder());
  }
}
