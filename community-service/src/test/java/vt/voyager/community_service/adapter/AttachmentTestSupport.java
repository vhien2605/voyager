package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.amqp.core.MessageBuilder;
import tools.jackson.databind.JsonNode;

/** Xin link, tải lên RustFS thật, gửi tin kèm file và đóng vai media-worker. */
abstract class AttachmentTestSupport extends ApiTestSupport {
  static final byte[] PICTURE = new byte[64];

  ChatEvents events;
  private String mediaQueue;
  private final List<JsonNode> mediaSeen = new ArrayList<>();

  @BeforeEach
  void tap() {
    events = new ChatEvents(rabbit);
    mediaQueue = "test.media." + UUID.randomUUID();
    rabbit.execute(
        channel -> {
          channel.exchangeDeclare("voyager.community", "topic", true);
          channel.queueDeclare(mediaQueue, false, false, false, null);
          channel.queueBind(mediaQueue, "voyager.community", "media.#");
          return null;
        });
  }

  @AfterEach
  void untap() {
    events.close();
    rabbit.execute(channel -> channel.queueDelete(mediaQueue));
    mediaSeen.clear();
  }

  static String file(String kind, String contentType, long size) {
    return "{\"kind\":\"%s\",\"contentType\":\"%s\",\"size\":%d}"
        .formatted(kind, contentType, size);
  }

  HttpResponse<String> requestUploads(Member me, String conversation, String... files) {
    return send(
        "POST",
        BASE + "/" + conversation + "/attachments",
        me.token(),
        "{\"files\":[" + String.join(",", files) + "]}");
  }

  HttpResponse<String> requestPictures(Member me, String conversation, int count) {
    var files = new String[count];
    for (int i = 0; i < count; i++) {
      files[i] = file("IMAGE", "image/jpeg", PICTURE.length);
    }
    return requestUploads(me, conversation, files);
  }

  /** PUT như trình duyệt: đúng hai header đã ký. */
  int put(String url, String contentType, byte[] bytes) {
    var request =
        HttpRequest.newBuilder(URI.create(url))
            .header("Content-Type", contentType)
            .PUT(HttpRequest.BodyPublishers.ofByteArray(bytes))
            .build();
    try {
      return http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    } catch (IOException | InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Xin link và không tải gì lên. */
  List<String> asked(Member me, String conversation, int count) {
    var response = requestPictures(me, conversation, count);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    var ids = new ArrayList<String>();
    body(response).path("items").forEach(it -> ids.add(it.path("attachmentId").asString()));
    return ids;
  }

  /** Xin link rồi tải đủ lên RustFS. */
  List<String> uploaded(Member me, String conversation, int count) {
    var response = requestPictures(me, conversation, count);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    var ids = new ArrayList<String>();
    for (var item : body(response).path("items")) {
      assertThat(put(item.path("uploadUrl").asString(), "image/jpeg", PICTURE)).isEqualTo(200);
      ids.add(item.path("attachmentId").asString());
    }
    return ids;
  }

  HttpResponse<String> sendFiles(
      Member me, String conversation, UUID clientId, String text, List<String> ids) {
    var body = new LinkedHashMap<String, Object>();
    body.put("clientMessageId", clientId);
    if (text != null) {
      body.put("text", text);
    }
    body.put("attachmentIds", ids);
    return send(
        "POST",
        BASE + "/" + conversation + "/messages",
        me.token(),
        json.writeValueAsString(body));
  }

  HttpResponse<String> sendFiles(Member me, String conversation, String text, List<String> ids) {
    return sendFiles(me, conversation, UUID.randomUUID(), text, ids);
  }

  HttpResponse<String> gallery(Member me, String conversation, String query) {
    return call("GET", BASE + "/" + conversation + "/attachments" + query, me.token());
  }

  static List<String> fileIds(JsonNode message) {
    var ids = new ArrayList<String>();
    message.path("attachments").forEach(it -> ids.add(it.path("id").asString()));
    return ids;
  }

  Map<String, Object> row(String attachment) {
    var rows =
        jdbc.queryForList("select * from message_attachments where id = ?::uuid", attachment);
    return rows.isEmpty() ? null : rows.getFirst();
  }

  private void result(UUID eventId, String type, String payload) {
    String envelope =
        ("{\"eventId\":\"%s\",\"type\":\"%s\",\"version\":1,"
                + "\"occurredAt\":\"2026-12-25T00:00:00Z\",\"payload\":%s}")
            .formatted(eventId, type, payload);
    rabbit.send("voyager.media", type, MessageBuilder.withBody(envelope.getBytes()).build());
  }

  void ready(UUID eventId, String attachment, UUID asset) {
    result(
        eventId,
        "media.attachment.ready",
        ("{\"attachmentId\":\"%s\",\"assetId\":\"%s\",\"width\":2048,\"height\":1536,"
                + "\"durationMs\":null}")
            .formatted(attachment, asset));
  }

  void ready(String attachment, UUID asset) {
    ready(UUID.randomUUID(), attachment, asset);
  }

  void failed(UUID eventId, String attachment, String code) {
    result(
        eventId,
        "media.attachment.failed",
        "{\"attachmentId\":\"%s\",\"code\":\"%s\"}".formatted(attachment, code));
  }

  /** Chờ consumer xử lý xong: event đã vào inbox. */
  void awaitHandled(UUID... eventIds) {
    for (var id : eventIds) {
      await(
          () ->
              jdbc.queryForObject(
                      "select count(*) from inbox_messages where event_id = ?", Long.class, id)
                  == 1);
    }
  }

  void awaitOutbox() {
    await(() -> jdbc.queryForObject("select count(*) from outbox_events", Long.class) == 0);
    pause(200);
  }

  /** Mọi event media.* đã phát từ đầu test. */
  List<JsonNode> media(String type) {
    for (var message = rabbit.receive(mediaQueue);
        message != null;
        message = rabbit.receive(mediaQueue)) {
      mediaSeen.add(json.readTree(message.getBody()));
    }
    return mediaSeen.stream().filter(it -> it.path("type").asString().equals(type)).toList();
  }

  /** Số lần assetId này được yêu cầu xoá. */
  long deletions(UUID asset) {
    return media("media.delete.requested").stream()
        .filter(it -> it.path("payload").path("assetId").asString().equals(asset.toString()))
        .count();
  }

  int changes(String conversation, long seq) {
    return (int)
        events.of(conversation, "chat.message.changed").stream()
            .filter(it -> it.path("payload").path("seq").asLong() == seq)
            .count();
  }
}
