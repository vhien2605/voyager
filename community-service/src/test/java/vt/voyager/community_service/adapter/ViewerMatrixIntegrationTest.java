package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ObjectNode;

/** TC-005: người ngoài không đọc, không ghi và không biết cuộc trò chuyện có tồn tại. */
class ViewerMatrixIntegrationTest extends ApiTestSupport {

  /** Mỗi thao tác có id trên đường dẫn; story sau thêm thao tác thì thêm vào đây. */
  private List<BiFunction<String, String, HttpResponse<String>>> operations(UUID replayed) {
    return List.of(
        (token, id) -> call("GET", BASE + "/" + id, token),
        (token, id) -> call("GET", BASE + "/" + id + "/messages", token),
        (token, id) -> call("GET", BASE + "/" + id + "/messages?around=1", token),
        (token, id) -> call("GET", BASE + "/" + id + "/messages/1", token),
        (token, id) -> call("GET", BASE + "/" + id + "/messages/99", token),
        (token, id) -> message(token, id, UUID.randomUUID(), "chen vào"),
        // Gửi lại đúng yêu cầu đã thành công của một thành viên.
        (token, id) -> message(token, id, replayed, "bí mật"),
        // Trả lời và thu hồi (STORY-004).
        (token, id) ->
            send(
                "POST",
                BASE + "/" + id + "/messages",
                token,
                "{\"clientMessageId\":\"%s\",\"text\":\"chen vào\",\"replyToSeq\":1}"
                    .formatted(UUID.randomUUID())),
        (token, id) -> call("DELETE", BASE + "/" + id + "/messages/1", token),
        (token, id) -> send("PUT", BASE + "/" + id + "/read", token, "{\"seq\":1}"),
        (token, id) -> send("PUT", BASE + "/" + id + "/mute", token, "{\"muted\":true}"),
        // Ảnh (STORY-005): xin tải lên, xem lại, gửi kèm file và gửi lại đúng tin đã kèm file.
        (token, id) ->
            send(
                "POST",
                BASE + "/" + id + "/attachments",
                token,
                "{\"files\":[{\"kind\":\"IMAGE\",\"contentType\":\"image/png\",\"size\":1}]}"),
        (token, id) -> call("GET", BASE + "/" + id + "/attachments", token),
        (token, id) ->
            send(
                "POST",
                BASE + "/" + id + "/messages",
                token,
                "{\"clientMessageId\":\"%s\",\"attachmentIds\":[\"%s\"]}"
                    .formatted(replayed, UUID.randomUUID())),
        // Nhóm (STORY-006): đổi tên, thêm, xoá, rời.
        (token, id) -> send("PATCH", BASE + "/" + id, token, "{\"name\":\"chen\",\"version\":0}"),
        (token, id) ->
            send(
                "POST",
                BASE + "/" + id + "/members",
                token,
                "{\"userIds\":[\"%s\"]}".formatted(UUID.randomUUID())),
        (token, id) -> call("DELETE", BASE + "/" + id + "/members/" + UUID.randomUUID(), token),
        // Tìm trong một cuộc trò chuyện (STORY-008).
        (token, id) ->
            send(
                "POST",
                BASE + "/search",
                token,
                "{\"q\":\"bí mật\",\"conversationId\":\"%s\"}".formatted(id)));
  }

  /** Tìm ở mọi cuộc trò chuyện: người ngoài không nhận chữ hay tên nào của họ. */
  private HttpResponse<String> search(String token, String q) {
    return send("POST", BASE + "/search", token, "{\"q\":\"" + q + "\"}");
  }

  private HttpResponse<String> message(String token, String id, UUID clientId, String text) {
    return send(
        "POST",
        BASE + "/" + id + "/messages",
        token,
        "{\"clientMessageId\":\"" + clientId + "\",\"text\":\"" + text + "\"}");
  }

  private List<?> snapshot(String conversation) {
    return List.of(
        jdbc.queryForList("select * from conversations where id = ?::uuid", conversation),
        jdbc.queryForList(
            "select * from conversation_members where conversation_id = ?::uuid order by user_id",
            conversation),
        jdbc.queryForList(
            // Đổi sang chữ: cột mảng của System line không so bằng được.
            "select to_jsonb(m)::text from messages m where conversation_id = ?::uuid order by seq",
            conversation),
        jdbc.queryForList(
            "select * from message_attachments where conversation_id = ?::uuid order by id",
            conversation));
  }

  private String withoutInstance(HttpResponse<String> response) {
    var problem = (ObjectNode) body(response);
    problem.remove("instance");
    return problem.toString();
  }

  @Test
  void outsidersGetTheSameAnswerAsForAConversationThatDoesNotExist() {
    var chat = chat();
    var replayed = UUID.randomUUID();
    message(chat.a().token(), chat.id(), replayed, "bí mật");
    var friend = member();
    USERS.befriend(chat.a().id(), friend.id());
    var admin = token(UUID.randomUUID(), KEY, List.of("USER", "ADMIN"), 300);
    var superAdmin = token(UUID.randomUUID(), KEY, List.of("USER", "ADMIN", "SUPER_ADMIN"), 300);
    var before = snapshot(chat.id());

    for (var token : List.of(friend.token(), member().token(), admin, superAdmin)) {
      var mine = call("GET", BASE, token);
      assertThat(mine.statusCode()).isEqualTo(200);
      assertThat(mine.body()).doesNotContain(chat.id(), "bí mật", chat.a().id().toString());
      assertThat(body(call("GET", BASE + "/unread-count", token)).path("count").asInt(-1))
          .isZero();
      var found = search(token, "bí mật");
      assertThat(found.statusCode()).as(found.body()).isEqualTo(200);
      assertThat(found.body()).doesNotContain(chat.id(), "bí mật", chat.a().id().toString());
      for (var operation : operations(replayed)) {
        var real = operation.apply(token, chat.id());
        var unknown = operation.apply(token, UUID.randomUUID().toString());

        assertThat(real.statusCode()).isEqualTo(404);
        assertThat(unknown.statusCode()).isEqualTo(404);
        assertThat(code(real)).isEqualTo("NOT_FOUND");
        assertThat(withoutInstance(real)).isEqualTo(withoutInstance(unknown));
        assertThat(real.body()).doesNotContain("bí mật", chat.a().id().toString());
      }
    }
    assertThat(snapshot(chat.id())).isEqualTo(before);
  }

  @Test
  void whoLeftOrWasRemovedFromAGroupIsAnOutsiderAlsoForRequestsThatOnceSucceeded() {
    var creator = member();
    var removed = member();
    var third = member();
    USERS.befriend(creator.id(), removed.id());
    USERS.befriend(creator.id(), third.id());
    var groupKey = UUID.randomUUID();
    var creation =
        "{\"clientRequestId\":\"%s\",\"name\":\"nhóm kín\",\"memberIds\":[\"%s\",\"%s\"]}"
            .formatted(groupKey, removed.id(), third.id());
    var created = send("POST", BASE + "/groups", creator.token(), creation);
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    var id = body(created).path("id").asString();
    message(creator.token(), id, UUID.randomUUID(), "bí mật");
    var replayed = UUID.randomUUID();
    var file =
        body(
                send(
                    "POST",
                    BASE + "/" + id + "/attachments",
                    removed.token(),
                    "{\"files\":[{\"kind\":\"IMAGE\",\"contentType\":\"image/png\",\"size\":1}]}"))
            .path("items")
            .get(0);
    var request =
        HttpRequest.newBuilder(URI.create(file.path("uploadUrl").asString()))
            .header("Content-Type", "image/png")
            .PUT(HttpRequest.BodyPublishers.ofByteArray(new byte[1]))
            .build();
    assertThat(put(request)).isEqualTo(200);
    var reply =
        "{\"clientMessageId\":\"%s\",\"text\":\"kèm ảnh\",\"replyToSeq\":2,\"attachmentIds\":[\"%s\"]}"
            .formatted(replayed, file.path("attachmentId").asString());
    var sent = send("POST", BASE + "/" + id + "/messages", removed.token(), reply);
    assertThat(sent.statusCode()).as(sent.body()).isEqualTo(201);
    assertThat(
            call("DELETE", BASE + "/" + id + "/members/" + removed.id(), creator.token())
                .statusCode())
        .isEqualTo(204);
    assertThat(
            call("DELETE", BASE + "/" + id + "/members/" + creator.id(), creator.token())
                .statusCode())
        .isEqualTo(204);
    var before = snapshot(id);

    for (var token : List.of(removed.token(), creator.token())) {
      for (var q : List.of("bí mật", "nhóm kín", "kèm ảnh")) {
        var found = search(token, q);
        assertThat(found.statusCode()).as(found.body()).isEqualTo(200);
        assertThat(found.body()).doesNotContain(id, "bí mật", "nhóm kín", "kèm ảnh");
      }
      for (var operation : operations(replayed)) {
        var real = operation.apply(token, id);
        var unknown = operation.apply(token, UUID.randomUUID().toString());

        assertThat(real.statusCode()).as(real.body()).isEqualTo(404);
        assertThat(withoutInstance(real)).isEqualTo(withoutInstance(unknown));
      }
    }
    for (var again :
        List.of(
            send("POST", BASE + "/" + id + "/messages", removed.token(), reply),
            send("POST", BASE + "/groups", creator.token(), creation))) {
      assertThat(again.statusCode()).as(again.body()).isEqualTo(404);
      assertThat(again.body()).doesNotContain("bí mật", "kèm ảnh", "nhóm kín", "voyager-chat");
    }
    assertThat(snapshot(id)).isEqualTo(before);
    // Người còn lại không thấy thiết lập riêng nào của người đã đi.
    assertThat(body(call("GET", BASE + "/" + id, third.token())).path("members")).hasSize(1);
  }

  private int put(HttpRequest request) {
    try {
      return http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    } catch (java.io.IOException | InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  @Test
  void invalidInputIsRefusedBeforeMembershipSoItTellsNothing() {
    var chat = chat();
    var outsider = member();

    for (var id : List.of(chat.id(), UUID.randomUUID().toString())) {
      assertThat(message(outsider.token(), id, UUID.randomUUID(), "  ").statusCode())
          .isEqualTo(400);
      assertThat(read(outsider, id, "?size=0").statusCode()).isEqualTo(400);
      assertThat(call("GET", BASE + "/" + id + "/messages/0", outsider.token()).statusCode())
          .isEqualTo(400);
      for (var body :
          List.of("{}", "{\"seq\":0}", "{\"seq\":1.5}", "{\"seq\":\"1\"}", "{\"seq\":null}")) {
        var refused = send("PUT", BASE + "/" + id + "/read", outsider.token(), body);
        assertThat(refused.statusCode()).as(body).isEqualTo(400);
        assertThat(code(refused)).as(body).isEqualTo("VALIDATION_FAILED");
      }
      for (var body :
          List.of("{}", "{\"muted\":\"true\"}", "{\"muted\":1}", "{\"muted\":null}")) {
        var refused = send("PUT", BASE + "/" + id + "/mute", outsider.token(), body);
        assertThat(refused.statusCode()).as(body).isEqualTo(400);
        assertThat(code(refused)).as(body).isEqualTo("VALIDATION_FAILED");
      }
    }
  }

  @Test
  void aMemberGets404ForAMessageNumberThatDoesNotExist() {
    var chat = chat();

    var response = call("GET", BASE + "/" + chat.id() + "/messages/1", chat.a().token());

    assertThat(response.statusCode()).isEqualTo(404);
    assertThat(code(response)).isEqualTo("NOT_FOUND");
  }

  @Test
  void callersWithoutTheUserRoleOrAValidSessionAreStoppedEverywhere() {
    var chat = chat();
    var replayed = UUID.randomUUID();
    message(chat.a().token(), chat.id(), replayed, "bí mật");
    var session = sessionToken(chat.a().id(), "dang-xuat");
    redis.opsForValue().set("revoked:sid:dang-xuat", "1");
    var lockedOut = member();
    redis.opsForValue().set("revoked:user:" + lockedOut.id(), "2999-01-01T00:00:00Z");
    var expired = token(chat.a().id(), KEY, List.of("USER"), -120);
    var forged = token(chat.a().id(), OTHER_KEY, List.of("USER"), 300);
    var before = snapshot(chat.id());

    for (var id : List.of(chat.id(), UUID.randomUUID().toString())) {
      for (var operation : operations(replayed)) {
        for (var token : new String[] {null, expired, forged, session, lockedOut.token()}) {
          var response = operation.apply(token, id);
          assertThat(response.statusCode()).isEqualTo(401);
          assertThat(code(response)).isEqualTo("UNAUTHENTICATED");
        }
        for (var token :
            List.of(serviceToken("social.internal.read"), serviceToken("ai.tools.read"))) {
          var response = operation.apply(token, id);
          assertThat(response.statusCode()).isEqualTo(403);
          assertThat(code(response)).isEqualTo("FORBIDDEN");
        }
      }
    }
    for (var path : List.of(BASE, BASE + "/unread-count")) {
      for (var token : new String[] {null, expired, forged, session, lockedOut.token()}) {
        assertThat(call("GET", path, token).statusCode()).isEqualTo(401);
      }
      assertThat(call("GET", path, serviceToken("social.internal.read")).statusCode())
          .isEqualTo(403);
    }
    var open = "{\"userId\":\"" + chat.b().id() + "\"}";
    var group = "{\"clientRequestId\":\"" + UUID.randomUUID() + "\",\"name\":\"n\",\"memberIds\":[]}";
    assertThat(send("POST", BASE + "/groups", null, group).statusCode()).isEqualTo(401);
    assertThat(send("POST", BASE + "/groups", session, group).statusCode()).isEqualTo(401);
    assertThat(
            send("POST", BASE + "/groups", serviceToken("social.internal.read"), group)
                .statusCode())
        .isEqualTo(403);
    assertThat(send("POST", BASE + "/direct", null, open).statusCode()).isEqualTo(401);
    assertThat(send("POST", BASE + "/direct", session, open).statusCode()).isEqualTo(401);
    assertThat(
            send("POST", BASE + "/direct", serviceToken("social.internal.read"), open)
                .statusCode())
        .isEqualTo(403);
    assertThat(snapshot(chat.id())).isEqualTo(before);
  }

  @Test
  void theStatementsOfTheStory4ServiceStillWorkOnTheNewSchema() {
    var chat = chat();
    message(chat.a().token(), chat.id(), UUID.randomUUID(), "trước");
    // Đúng các cột bản story 4 ghi và đọc: V4 không đổi bảng nào đã có.
    jdbc.update(
        "insert into messages"
            + " (conversation_id, seq, sender_id, client_message_id, kind, body, sent_at,"
            + " reply_to_seq) values (?::uuid, 2, ?, gen_random_uuid(), 'TEXT', 'cũ', now(), 1)",
        chat.id(),
        chat.b().id());
    jdbc.update("update conversations set last_seq = 2 where id = ?::uuid", chat.id());
    jdbc.update(
        "update messages set body = '', reply_to_seq = null, recalled_at = now()"
            + " where conversation_id = ?::uuid and seq = 1",
        chat.id());

    assertThat(body(read(chat.a(), chat.id(), "")).path("items")).hasSize(2);
    assertThat(
            jdbc.queryForList(
                "select column_name from information_schema.columns"
                    + " where table_name = 'messages' order by ordinal_position",
                String.class))
        .containsExactly(
            "conversation_id",
            "seq",
            "sender_id",
            "client_message_id",
            "kind",
            "body",
            "sent_at",
            "reply_to_seq",
            "recalled_at",
            "action",
            "subjects",
            "new_admin",
            "search_text",
            // V13 (M17), được để trống: câu ghi cũ ở trên không nhắc tới cột này.
            "shared_post_id");
  }

  @Test
  void nothingOutsideTheApiIsReachable() {
    var a = member();

    assertThat(call("GET", "/actuator/env", a.token()).statusCode()).isEqualTo(403);
    assertThat(call("GET", "/login", null).statusCode()).isEqualTo(401);
    assertThat(call("GET", "/oauth2/authorization/keycloak", null).statusCode()).isEqualTo(401);
  }
}
