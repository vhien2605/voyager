package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.JsonNode;

/** TC-016: thu hồi xoá thật. */
@ExtendWith(OutputCaptureExtension.class)
class RecallIntegrationTest extends ApiTestSupport {
  @Autowired DataSource dataSource;
  private ChatEvents events;

  @BeforeEach
  void tap() {
    events = new ChatEvents(rabbit);
  }

  @AfterEach
  void untap() {
    events.close();
  }

  private static String secret() {
    return UUID.randomUUID().toString().replace("-", "");
  }

  private static int occurrences(String text, String part) {
    return text.split(part, -1).length - 1;
  }

  /** Bản dump cả database, chạy pg_dump ngay trong container. */
  private static String dump() throws IOException, InterruptedException {
    var result =
        POSTGRES.execInContainer(
            "pg_dump", "-U", POSTGRES.getUsername(), "-d", POSTGRES.getDatabaseName());
    assertThat(result.getExitCode()).isZero();
    return result.getStdout();
  }

  private void awaitOutbox() {
    await(() -> jdbc.queryForObject("select count(*) from outbox_events", Long.class) == 0);
  }

  @Test
  void aRecalledTextIsGoneFromTheDatabaseAndFromEveryAnswer(CapturedOutput output)
      throws Exception {
    var chat = chat();
    var secret = secret();
    var clientId = UUID.randomUUID();
    post(chat.b(), chat.id(), "câu hỏi");
    assertThat(reply(chat.a(), chat.id(), clientId, secret, "1").statusCode()).isEqualTo(201);
    reply(chat.b(), chat.id(), "nhắc lại", 2);
    var last = secret();
    post(chat.a(), chat.id(), last);
    read(chat.b(), chat.id(), "");
    markRead(chat.b(), chat.id(), 3);
    // Đối chứng: trước khi thu hồi, đúng phép tìm này thấy chữ, và dòng cuối danh sách có nó.
    var before = dump();
    assertThat(occurrences(before, secret)).isEqualTo(1);
    assertThat(occurrences(before, last)).isEqualTo(1);
    assertThat(list(chat.b(), "").body()).contains(last);
    var pointersA = pointers(chat.a(), chat.id());
    var pointersB = pointers(chat.b(), chat.id());
    int unreadB = unread(chat.b());
    awaitOutbox();

    for (long seq : List.of(2L, 4L)) {
      var first = recall(chat.a(), chat.id(), seq);
      var second = recall(chat.a(), chat.id(), seq);
      assertThat(List.of(first.statusCode(), second.statusCode())).containsExactly(204, 204);
    }

    awaitOutbox();
    pause(500);
    var changed = events.of(chat.id(), "chat.message.changed");
    assertThat(changed)
        .extracting(it -> it.path("payload").path("seq").asLong())
        .containsExactlyInAnyOrder(2L, 4L);
    var payload = changed.getFirst().path("payload");
    assertThat(payload.propertyNames())
        .containsExactlyInAnyOrder("conversationId", "seq", "recipientIds");
    assertThat(payload.path("recipientIds").valueStream().map(JsonNode::asString))
        .containsExactlyInAnyOrder(chat.a().id().toString(), chat.b().id().toString());
    assertThat(events.of(chat.id()).toString()).doesNotContain(secret, last);
    var after = dump();
    assertThat(occurrences(after, secret)).isZero();
    assertThat(occurrences(after, last)).isZero();

    var page = read(chat.b(), chat.id(), "");
    var one = message(chat.b(), chat.id(), 2);
    var listed = list(chat.b(), "");
    for (var response : List.of(page, one, listed)) {
      assertThat(response.statusCode()).isEqualTo(200);
      assertThat(response.body()).doesNotContain(secret, last);
    }
    var recalled = body(one);
    assertThat(body(page).path("items").get(1)).isEqualTo(recalled);
    assertThat(recalled.path("text").asString("?")).isEmpty();
    assertThat(recalled.path("recalled").asBoolean()).isTrue();
    // Tin đã thu hồi không còn hiện trích dẫn của chính nó; seq, người gửi, giờ, loại còn nguyên.
    assertThat(recalled.path("replyTo").isNull()).isTrue();
    assertThat(recalled.path("seq").asLong()).isEqualTo(2);
    assertThat(recalled.path("senderId").asString()).isEqualTo(chat.a().id().toString());
    assertThat(recalled.path("kind").asString()).isEqualTo("TEXT");
    assertThat(recalled.path("sentAt").asString()).endsWith("Z");
    var quote = body(page).path("items").get(2).path("replyTo");
    assertThat(quote.path("seq").asLong()).isEqualTo(2);
    assertThat(quote.path("text").asString("?")).isEmpty();
    assertThat(quote.path("recalled").asBoolean()).isTrue();
    var summary = body(listed).path("items").get(0).path("lastMessage");
    assertThat(summary.path("seq").asLong()).isEqualTo(4);
    assertThat(summary.path("text").asString("?")).isEmpty();
    assertThat(summary.path("recalled").asBoolean()).isTrue();

    // Con trỏ, số chưa đọc và số thứ tự không đổi.
    assertThat(pointers(chat.a(), chat.id())).isEqualTo(pointersA);
    assertThat(pointers(chat.b(), chat.id())).isEqualTo(pointersB);
    assertThat(unread(chat.b())).isEqualTo(unreadB).isEqualTo(1);
    assertThat(body(page).path("lastSeq").asLong()).isEqualTo(4);

    var again = reply(chat.a(), chat.id(), clientId, secret, "1");
    assertThat(again.statusCode()).isEqualTo(200);
    assertThat(body(again).path("recalled").asBoolean()).isTrue();
    assertThat(body(again).path("text").asString("?")).isEmpty();
    assertThat(body(again).path("clientMessageId").asString()).isEqualTo(clientId.toString());
    assertThat(count("messages", chat.id())).isEqualTo(4);
    assertThat(output.getAll()).doesNotContain(secret, last);
  }

  @Test
  void theListKeepsItsOrder() {
    var chat = chat();
    var other = member();
    USERS.befriend(chat.a().id(), other.id());
    var newer = body(open(chat.a(), other.id())).path("id").asString();
    post(chat.a(), chat.id(), "cũ hơn");
    post(chat.a(), newer, "mới hơn");

    assertThat(recall(chat.a(), chat.id(), 1).statusCode()).isEqualTo(204);

    assertThat(
            body(list(chat.a(), ""))
                .path("items")
                .valueStream()
                .map(it -> it.path("id").asString()))
        .containsExactly(newer, chat.id());
  }

  @Test
  void onlyTheSenderMayRecallAndNeverASystemLine() {
    var a = member();
    var admin = member();
    var other = member();
    var group = group(List.of(a, admin, other));
    jdbc.update(
        "update conversation_members set role = 'ADMIN'"
            + " where conversation_id = ?::uuid and user_id = ?",
        group,
        admin.id());
    insert(group, 1, a, "TEXT", "của A");
    insert(group, 2, a, "SYSTEM", "A đổi tên nhóm");
    var before = rows(group);

    for (var attempt :
        List.of(
            recall(other, group, 1), recall(admin, group, 1), recall(a, group, 2),
            recall(admin, group, 2))) {
      assertThat(attempt.statusCode()).isEqualTo(403);
      assertThat(code(attempt)).isEqualTo("NOT_MESSAGE_SENDER");
      assertThat(attempt.body()).doesNotContain("của A", "đổi tên");
    }
    var unknownSeq = recall(a, group, 9);
    assertThat(unknownSeq.statusCode()).isEqualTo(404);
    assertThat(code(unknownSeq)).isEqualTo("NOT_FOUND");
    for (var bad : List.of("0", "-1", "x")) {
      var response = call("DELETE", BASE + "/" + group + "/messages/" + bad, a.token());
      assertThat(response.statusCode()).as(bad).isEqualTo(400);
      assertThat(code(response)).as(bad).isEqualTo("VALIDATION_FAILED");
    }

    jdbc.update(
        "delete from conversation_members where conversation_id = ?::uuid and user_id = ?",
        group,
        a.id());
    var removed = recall(a, group, 1);
    var unknown = recall(a, UUID.randomUUID().toString(), 1);
    assertThat(removed.statusCode()).isEqualTo(404);
    assertThat(withoutInstance(removed)).isEqualTo(withoutInstance(unknown));
    assertThat(rows(group)).isEqualTo(before);
    pause(500);
    assertThat(events.of(group)).isEmpty();
  }

  private String withoutInstance(java.net.http.HttpResponse<String> response) {
    var problem = (tools.jackson.databind.node.ObjectNode) body(response);
    problem.remove("instance");
    return problem.toString();
  }

  private List<?> rows(String conversation) {
    return jdbc.queryForList(
        "select * from messages where conversation_id = ?::uuid order by seq", conversation);
  }

  @Test
  void theSenderCanRecallAfterUnfriendingAndAfterABlock() {
    var unfriended = chat();
    post(unfriended.a(), unfriended.id(), "một");
    USERS.unfriend(unfriended.a().id(), unfriended.b().id());
    redis.delete(messageableKey(unfriended.a(), unfriended.b()));
    var blocked = chat();
    post(blocked.a(), blocked.id(), "hai");
    USERS.block(blocked.b().id(), blocked.a().id());
    redis.delete(messageableKey(blocked.a(), blocked.b()));

    assertThat(recall(unfriended.a(), unfriended.id(), 1).statusCode()).isEqualTo(204);
    assertThat(recall(blocked.a(), blocked.id(), 1).statusCode()).isEqualTo(204);
  }

  @Test
  void anOutsiderGets404WithoutWaitingForTheLock() throws Exception {
    var chat = chat();
    post(chat.a(), chat.id(), "chờ");
    var outsider = chat().a();
    java.net.http.HttpResponse<String> refused;
    try (var holder = dataSource.getConnection()) {
      holder.setAutoCommit(false);
      try (var lock =
          holder.prepareStatement("select 1 from conversations where id = ?::uuid for update")) {
        lock.setString(1, chat.id());
        lock.executeQuery();
        refused = recall(outsider, chat.id(), 1);
      }
      holder.rollback();
    }

    assertThat(refused.statusCode()).isEqualTo(404);
  }

  @Test
  void aLockHeldTooLongGives409AndTheRecallWorksLater() throws Exception {
    var chat = chat();
    post(chat.a(), chat.id(), "chờ");
    java.net.http.HttpResponse<String> blocked;
    try (var holder = dataSource.getConnection()) {
      holder.setAutoCommit(false);
      try (var lock =
          holder.prepareStatement("select 1 from conversations where id = ?::uuid for update")) {
        lock.setString(1, chat.id());
        lock.executeQuery();
        blocked = recall(chat.a(), chat.id(), 1);
      }
      holder.rollback();
    }

    assertThat(blocked.statusCode()).isEqualTo(409);
    assertThat(code(blocked)).isEqualTo("CONFLICT");
    assertThat(recall(chat.a(), chat.id(), 1).statusCode()).isEqualTo(204);
  }
}
