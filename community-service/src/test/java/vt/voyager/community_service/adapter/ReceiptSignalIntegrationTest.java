package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** TC-014: tín hiệu Đã nhận, Đã xem gộp mỗi giây, không qua outbox. */
class ReceiptSignalIntegrationTest extends ApiTestSupport {
  private static final String TYPE = "chat.receipts.changed";
  private ChatEvents events;

  @BeforeEach
  void tap() {
    events = new ChatEvents(rabbit);
  }

  @AfterEach
  void untap() {
    events.close();
  }

  private static List<String> receipt(JsonNode event) {
    var all = new ArrayList<String>();
    event
        .path("payload")
        .path("receipts")
        .forEach(
            it ->
                all.add(
                    it.path("userId").asString()
                        + " "
                        + it.path("deliveredSeq").asLong()
                        + "/"
                        + it.path("readSeq").asLong()));
    return all;
  }

  @Test
  void fortyNineReadersInOneSecondMakeAtMostTwoSignalsWithTheFinalValues() throws Exception {
    var members = IntStream.range(0, 50).mapToObj(i -> member()).toList();
    var id = group(members);
    assertThat(post(members.getFirst(), id, "chào nhóm").statusCode()).isEqualTo(201);
    List<Callable<HttpResponse<String>>> calls =
        members.stream()
            .skip(1)
            .<Callable<HttpResponse<String>>>map(it -> () -> markRead(it, id, 1))
            .toList();
    long started = System.nanoTime();

    var answers = together(calls);

    var taken = since(started);
    System.out.println("ĐO 49 lượt Đã xem cùng lúc: " + taken);
    assertThat(taken).isLessThan(Duration.ofSeconds(1));
    assertThat(answers).extracting(HttpResponse::statusCode).containsOnly(204);
    pause(2500);
    var signals = events.of(id, TYPE);
    assertThat(signals).hasSizeBetween(1, 2);
    var latest = new HashMap<String, String>();
    for (var signal : signals) {
      assertThat(signal.path("payload").propertyNames())
          .containsExactlyInAnyOrder("conversationId", "receipts", "recipientIds");
      signal
          .path("payload")
          .path("receipts")
          .forEach(
              it ->
                  assertThat(it.propertyNames())
                      .containsExactlyInAnyOrder("userId", "deliveredSeq", "readSeq"));
      var recipients = new ArrayList<String>();
      signal.path("payload").path("recipientIds").forEach(it -> recipients.add(it.asString()));
      assertThat(recipients)
          .containsExactlyInAnyOrderElementsOf(
              members.stream().map(it -> it.id().toString()).toList());
      receipt(signal).forEach(it -> latest.put(it.split(" ")[0], it.split(" ")[1]));
    }
    // Người gửi không đổi con trỏ qua GET hay PUT read, nên không có trong tín hiệu.
    assertThat(latest.keySet())
        .containsExactlyInAnyOrderElementsOf(
            members.stream().skip(1).map(it -> it.id().toString()).toList());
    assertThat(latest.values()).containsOnly("1/1");
    assertThat(
            jdbc.queryForObject(
                "select count(*) from outbox_events where type = ?", Long.class, TYPE))
        .isZero();
  }

  @Test
  void everyWayOfMovingAPointerSignalsOnlyThatPersonAndNothingElseDoes() {
    var chat = chat();
    post(chat.a(), chat.id(), "một");
    pause(1500);
    assertThat(events.of(chat.id(), TYPE)).isEmpty();
    var b = chat.b().id().toString();

    list(chat.b(), "");
    await(() -> events.of(chat.id(), TYPE).size() == 1);
    assertThat(receipt(events.of(chat.id(), TYPE).getLast())).containsExactly(b + " 1/0");

    markRead(chat.b(), chat.id(), 1);
    await(() -> events.of(chat.id(), TYPE).size() == 2);
    assertThat(receipt(events.of(chat.id(), TYPE).getLast())).containsExactly(b + " 1/1");

    post(chat.a(), chat.id(), "hai");
    read(chat.b(), chat.id(), "");
    await(() -> events.of(chat.id(), TYPE).size() == 3);
    assertThat(receipt(events.of(chat.id(), TYPE).getLast())).containsExactly(b + " 2/1");

    // Không con trỏ nào tiến: không có tín hiệu.
    list(chat.b(), "");
    read(chat.b(), chat.id(), "");
    markRead(chat.b(), chat.id(), 1);
    mute(chat.b(), chat.id(), true);
    pause(1500);
    assertThat(events.of(chat.id(), TYPE)).hasSize(3);
  }
}
