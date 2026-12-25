package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** TC-019: 20 video một ngày, kể cả khi xin và gửi song song. */
class VideoQuotaIntegrationTest extends VideoTestSupport {
  private static final int ROUNDS = 50;
  private static final Duration HOUR = Duration.ofHours(1);
  private static final Duration DAY = Duration.ofHours(24);

  @Autowired DataSource dataSource;

  @Test
  void fiveRequestsAtNineteenLetExactlyOneThrough() throws Exception {
    long deadlocks = deadlocks();
    for (int round = 0; round < ROUNDS; round++) {
      var chat = chat();
      var other = secondChat(chat.a());
      sentUses(chat.a(), 19);

      var requests = new ArrayList<Callable<HttpResponse<String>>>();
      for (int i = 0; i < 5; i++) {
        var conversation = i % 2 == 0 ? chat.id() : other;
        requests.add(() -> requestVideo(chat.a(), conversation));
      }
      var answers = together(requests);

      assertThat(codes(answers))
          .as("vòng " + round)
          .containsExactlyInAnyOrder(201, 429, 429, 429, 429);
      assertThat(useCount(chat.a())).as("vòng " + round).isEqualTo(20);
      assertThat(count("message_attachments", chat.id()) + count("message_attachments", other))
          .isEqualTo(1);
      var winner =
          answers.stream().filter(it -> it.statusCode() == 201).findFirst().orElseThrow();
      var id = body(winner).path("items").get(0).path("attachmentId").asString();
      var expected = useTime(id, "requested_at").plus(HOUR);
      for (var answer : answers) {
        if (answer.statusCode() == 429) {
          assertThat(retryAt(answer)).as("vòng " + round).isEqualTo(expected);
        }
      }
    }
    assertThat(deadlocks()).isEqualTo(deadlocks);
  }

  @Test
  void retryAtIsTheEarliestMomentAUseStopsCounting() {
    CLOCK.pin(CLOCK.instant().truncatedTo(ChronoUnit.SECONDS));
    var now = CLOCK.instant();

    var sentFirst = chat();
    uses(sentFirst.a(), 19, Duration.ofMinutes(10), null);
    uses(sentFirst.a(), 1, DAY, DAY.minus(Duration.ofMinutes(30)));
    assertThat(retryAt(requestVideo(sentFirst.a(), sentFirst.id())))
        .isEqualTo(now.plus(Duration.ofMinutes(30)));

    var pendingFirst = chat();
    uses(pendingFirst.a(), 1, Duration.ofMinutes(50), null);
    uses(pendingFirst.a(), 19, DAY, DAY.minus(HOUR));
    assertThat(retryAt(requestVideo(pendingFirst.a(), pendingFirst.id())))
        .isEqualTo(now.plus(Duration.ofMinutes(10)));
    assertThat(useCount(pendingFirst.a())).isEqualTo(20);
    assertThat(count("message_attachments", pendingFirst.id())).isZero();

    // Đúng 1 giờ và đúng 24 giờ thì thôi tính.
    var edges = chat();
    uses(edges.a(), 1, HOUR, null);
    uses(edges.a(), 1, DAY, DAY);
    sentUses(edges.a(), 19);
    assertThat(requestVideo(edges.a(), edges.id()).statusCode()).isEqualTo(201);
  }

  @Test
  void anAbandonedRequestCountsForOneHour() {
    var chat = chat();
    sentUses(chat.a(), 19);
    askedVideo(chat.a(), chat.id());

    CLOCK.advance(Duration.ofMinutes(59));
    assertThat(requestVideo(chat.a(), chat.id()).statusCode()).isEqualTo(429);
    CLOCK.advance(Duration.ofMinutes(2));
    assertThat(requestVideo(chat.a(), chat.id()).statusCode()).isEqualTo(201);
    // Ảnh không tính vào giới hạn video.
    assertThat(requestPictures(chat.a(), chat.id(), 10).statusCode()).isEqualTo(201);
  }

  @Test
  void recallingEveryVideoAndDeletingTheGroupGivesNothingBack() {
    var owner = member();
    var friend = friendOf(owner, "An");
    var other = friendOf(owner, "Bình");
    var group = newGroup(owner, friend, other);
    var seqs = new ArrayList<Long>();
    for (int i = 0; i < 20; i++) {
      var id = uploadedVideo(owner, group);
      var sent = sendFiles(owner, group, null, List.of(id));
      assertThat(sent.statusCode()).as(sent.body()).isEqualTo(201);
      seqs.add(body(sent).path("seq").asLong());
    }
    for (var seq : seqs) {
      assertThat(recall(owner, group, seq).statusCode()).isEqualTo(204);
    }
    assertThat(requestVideo(owner, group).statusCode()).isEqualTo(429);

    assertThat(leave(friend, group).statusCode()).isEqualTo(204);
    assertThat(leave(other, group).statusCode()).isEqualTo(204);
    assertThat(leave(owner, group).statusCode()).isEqualTo(204);

    assertThat(count("conversation_members", group)).isZero();
    assertThat(useCount(owner)).isEqualTo(20);
    var chat = secondChat(owner);
    assertThat(requestVideo(owner, chat).statusCode()).isEqualTo(429);
  }

  @Test
  void aVideoSentAtMinute59StaysSentAfterTheJobAtMinute60() {
    var chat = chat();
    var id = uploadedVideo(chat.a(), chat.id());
    CLOCK.advance(Duration.ofMinutes(59));
    var sent = sendFiles(chat.a(), chat.id(), null, List.of(id));
    assertThat(sent.statusCode()).as(sent.body()).isEqualTo(201);
    CLOCK.advance(Duration.ofMinutes(1));

    cleanUp();

    assertThat(useTime(id, "sent_at")).isNotNull();
    sentUses(chat.a(), 19);
    assertThat(requestVideo(chat.a(), chat.id()).statusCode()).isEqualTo(429);
  }

  @Test
  void theJobRemovesUsesOnlyAfterADay() {
    var chat = chat();
    var a = chat.a();
    var almost = DAY.minus(Duration.ofMinutes(1));
    var past = DAY.plus(Duration.ofMinutes(1));
    uses(a, 1, almost, null);
    uses(a, 1, past, null);
    // Xin đã lâu nhưng gửi chưa đủ 24 giờ: tính theo giờ gửi.
    uses(a, 1, past, almost);
    uses(a, 1, past.plus(HOUR), past);

    cleanUp();

    assertThat(useCount(a)).isEqualTo(2);
  }

  /** Gửi ở sát mốc 1 giờ trong khi xin thêm: không bao giờ thành 21 lượt. */
  @Test
  void sendingAtTheHourWhileAskingNeverMakesTwentyOne() throws Exception {
    long deadlocks = deadlocks();
    int sentWins = 0;
    int askWins = 0;
    for (int round = 0; round < ROUNDS; round++) {
      var chat = chat();
      var other = secondChat(chat.a());
      sentUses(chat.a(), 19);
      var id = uploadedVideo(chat.a(), chat.id());
      // Còn lại 0 đến 98 ms trước khi hết 1 giờ.
      age(id, HOUR.minusMillis((round % 50) * 2L));

      var answers =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> sendFiles(chat.a(), chat.id(), null, List.of(id)),
                  () -> requestVideo(chat.a(), other)));

      int send = answers.get(0).statusCode();
      int ask = answers.get(1).statusCode();
      assertThat(send).as("vòng " + round).isIn(201, 400);
      assertThat(ask).as("vòng " + round).isIn(201, 429);
      assertThat(send == 201 && ask == 201).as("vòng " + round + ": 21 lượt").isFalse();
      sentWins += send == 201 ? 1 : 0;
      askWins += ask == 201 ? 1 : 0;
    }
    System.out.println(
        "Sát mốc 1 giờ: gửi được " + sentWins + ", xin được " + askWins + " / " + ROUNDS);
    assertThat(sentWins).isPositive();
    assertThat(askWins).isPositive();
    assertThat(deadlocks()).isEqualTo(deadlocks);
  }

  // Hai ca dưới không nhờ may rủi: giữ một khoá từ ngoài rồi cho các yêu cầu chạy vào.

  @Test
  void aSendHoldsThePersonWhileItWaitsForTheConversation() throws Exception {
    var chat = chat();
    var other = secondChat(chat.a());
    sentUses(chat.a(), 19);
    var id = uploadedVideo(chat.a(), chat.id());
    age(id, HOUR.minusSeconds(5));
    CompletableFuture<HttpResponse<String>> sending;
    CompletableFuture<HttpResponse<String>> asking;
    try (Connection holder = dataSource.getConnection()) {
      holder.setAutoCommit(false);
      lock(holder, "select 1 from conversations where id = ?::uuid for update", chat.id());
      sending =
          CompletableFuture.supplyAsync(
              () -> sendFiles(chat.a(), chat.id(), null, List.of(id)));
      awaitBlocked(1);
      asking = CompletableFuture.supplyAsync(() -> requestVideo(chat.a(), other));
      // Yêu cầu xin phải đứng chờ người gửi, không được đếm trong lúc tin chưa ghi xong.
      awaitBlocked(2);
      holder.commit();
    }
    assertThat(sending.get(10, TimeUnit.SECONDS).statusCode()).isEqualTo(201);
    assertThat(asking.get(10, TimeUnit.SECONDS).statusCode()).isEqualTo(429);
  }

  @Test
  void theAgeOfARequestIsJudgedUnderTheLock() throws Exception {
    var chat = chat();
    var id = uploadedVideo(chat.a(), chat.id());
    age(id, HOUR.minusSeconds(5));
    CompletableFuture<HttpResponse<String>> sending;
    try (Connection holder = dataSource.getConnection()) {
      holder.setAutoCommit(false);
      lock(
          holder,
          "select pg_advisory_xact_lock(hashtextextended(?, 0))",
          "video:" + chat.a().id());
      sending =
          CompletableFuture.supplyAsync(
              () -> sendFiles(chat.a(), chat.id(), null, List.of(id)));
      awaitBlocked(1);
      CLOCK.advance(Duration.ofSeconds(10));
      holder.commit();
    }
    var answer = sending.get(10, TimeUnit.SECONDS);
    assertThat(answer.statusCode()).as(answer.body()).isEqualTo(400);
    assertThat(body(answer).path("field").asString()).isEqualTo("attachmentIds");
    assertThat(useTime(id, "sent_at")).isNull();
    assertThat(count("messages", chat.id())).isZero();
  }

  /** Như đã xin từ {@code ago} trước. */
  private void age(String id, Duration ago) {
    var at = CLOCK.instant().minus(ago).atOffset(java.time.ZoneOffset.UTC);
    jdbc.update("update video_sends set requested_at = ? where attachment_id = ?::uuid", at, id);
    jdbc.update("update message_attachments set created_at = ? where id = ?::uuid", at, id);
  }

  private static void lock(Connection holder, String sql, String value) throws SQLException {
    try (var statement = holder.prepareStatement(sql)) {
      statement.setString(1, value);
      statement.execute();
    }
  }

  private void awaitBlocked(long count) {
    await(
        () ->
            jdbc.queryForObject(
                    "select count(*) from pg_stat_activity where wait_event_type = 'Lock'",
                    Long.class)
                >= count);
  }
}
