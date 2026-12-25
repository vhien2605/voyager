package vt.voyager.notification_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import vt.voyager.notification_service.adapter.inbound.scheduler.CleanupJob;

/** TC-017, TC-018 của M16. */
class BellIntegrationTest extends NotificationTestSupport {
  private final Instant now = Instant.now();
  private Member binh;
  @Autowired CleanupJob cleanup;
  @Autowired Clock clock;

  @BeforeEach
  void members() {
    binh = member("Bình");
  }

  @Test
  void pagesNewestFirstSkippingLockedPeopleWithoutLeavingGaps() {
    var senders = new ArrayList<Member>();
    for (int i = 0; i < 24; i++) {
      senders.add(member("Người " + i));
      deliver(invitation(senders.get(i), i));
    }
    for (int i = 0; i < 3; i++) {
      deliver(followed(member("Fan " + i), binh, now.plusSeconds(100 + i)));
    }
    USERS.names.remove(senders.get(23).id().toString());

    var first = bell(binh, "");
    var second = bell(binh, "?cursor=" + first.get("nextCursor").asString());

    assertThat(items(first)).hasSize(20);
    assertThat(items(first).getFirst().get("kind").asString()).isEqualTo("NEW_FOLLOWERS");
    assertThat(items(first).getFirst().get("peopleCount").asInt()).isEqualTo(3);
    assertThat(name(items(first).get(1))).isEqualTo("Người 22");
    assertThat(items(second)).hasSize(4);
    assertThat(name(items(second).getLast())).isEqualTo("Người 0");
    assertThat(second.get("nextCursor").isNull()).isTrue();
    assertThat(unread(binh)).isEqualTo(24);
  }

  @Test
  void marksOneAsReadAndAnswersTheSameWhenRepeated() {
    deliver(invitation(member("An"), 0), invitation(member("Chi"), 1));
    long id = items(bell(binh, "")).getFirst().get("id").asLong();

    assertThat(read(binh, id).statusCode()).isEqualTo(204);
    assertThat(read(binh, id).statusCode()).isEqualTo(204);

    assertThat(unread(binh)).isEqualTo(1);
    assertThat(items(bell(binh, "")).getFirst().get("read").asBoolean()).isTrue();
  }

  @Test
  void nobodyElseCanSeeOrMarkIt() {
    var an = member("An");
    deliver(invitation(an, 0));
    long id = items(bell(binh, "")).getFirst().get("id").asLong();

    assertThat(items(bell(an, ""))).isEmpty();
    assertThat(read(an, id).statusCode()).isEqualTo(404);
    assertThat(readAll(an, id).statusCode()).isEqualTo(204);
    assertThat(unread(binh)).isEqualTo(1);
    assertThat(call("GET", "/api/notifications", null).statusCode()).isEqualTo(401);
  }

  @Test
  void readingAllStopsAtTheNewestOneSeen() {
    for (int i = 0; i < 3; i++) {
      deliver(invitation(member("Người " + i), i));
    }
    long seen = items(bell(binh, "")).getFirst().get("position").asLong();
    deliver(invitation(member("Đến sau"), 9));

    assertThat(readAll(binh, seen).statusCode()).isEqualTo(204);

    assertThat(unread(binh)).isEqualTo(1);
    assertThat(name(items(bell(binh, "")).getFirst())).isEqualTo("Đến sau");
  }

  @Test
  void aFollowerWhoComesAfterTheGroupWasSeenStaysUnread() {
    deliver(followed(member("Trước"), binh, now));
    long seen = items(bell(binh, "")).getFirst().get("position").asLong();
    deliver(followed(member("Sau"), binh, now.plusSeconds(1)));

    readAll(binh, seen);
    assertThat(unread(binh)).isEqualTo(1);

    long latest = items(bell(binh, "")).getFirst().get("position").asLong();
    readAll(binh, latest);
    deliver(followed(member("Sau nữa"), binh, now.plusSeconds(2)));
    assertThat(items(bell(binh, ""))).extracting(it -> it.get("peopleCount").asInt())
        .containsExactly(1, 2);
  }

  @Test
  void readingWhileFollowersArriveLosesNobody() throws Exception {
    for (int round = 0; round < 50; round++) {
      emptyDatabase();
      deliver(followed(member("Đầu"), binh, now));
      long id = items(bell(binh, "")).getFirst().get("id").asLong();
      long position = items(bell(binh, "")).getFirst().get("position").asLong();
      var late = followed(member("Sau"), binh, now.plusSeconds(1));

      var answers =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> readAll(binh, position),
                  () -> read(binh, id),
                  () -> {
                    deliver(late);
                    return readAll(binh, 0);
                  }));

      assertThat(answers).extracting(HttpResponse::statusCode).allMatch(it -> it == 204 || it == 404);
      assertThat(
              items(bell(binh, "")).stream().mapToInt(it -> it.get("peopleCount").asInt()).sum())
          .isEqualTo(2);
    }
  }

  @Test
  void rejectsAWrongCursorOrSize() {
    for (String query : List.of("?cursor=abc", "?cursor=-1", "?size=0", "?size=21")) {
      assertThat(call("GET", "/api/notifications" + query, binh.token()).statusCode())
          .as(query)
          .isEqualTo(400);
    }
    assertThat(send("PUT", "/api/notifications/read-all", binh.token(), "{}").statusCode())
        .isEqualTo(400);
  }

  @Test
  void showsTheNewNameAndAsksWithAServiceToken() {
    var an = member("Tên cũ");
    deliver(invitation(an, 0));
    assertThat(name(items(bell(binh, "")).getFirst())).isEqualTo("Tên cũ");
    int calls = USERS.calls.get();
    bell(binh, "");
    assertThat(USERS.calls.get()).as("lần hai đọc từ cache").isEqualTo(calls);

    USERS.name(an.id(), "Tên mới");
    redis.delete("user-summary:" + an.id());

    assertThat(name(items(bell(binh, "")).getFirst())).isEqualTo("Tên mới");
    assertThat(USERS.authorizations).containsOnly("Bearer service-token");
    assertThat(redis.getExpire("user-summary:" + an.id())).isBetween(50L, 60L);
  }

  @Test
  void stillOpensWithoutNamesWhenUserServiceIsDown() {
    var an = member("An");
    deliver(invitation(an, 0));
    USERS.down = true;

    var line = items(bell(binh, "")).getFirst();

    assertThat(line.get("people").get(0).get("userId").asString()).isEqualTo(an.id().toString());
    assertThat(line.get("people").get(0).get("displayName").isNull()).isTrue();
    assertThat(unread(binh)).isEqualTo(1);
  }

  @Test
  void keepsTheCachedNamesWhenOnlyTheUnknownOnesCannotBeAsked() {
    var an = member("An");
    var locked = member("Khoá");
    USERS.names.remove(locked.id().toString());
    deliver(invitation(an, 0), invitation(locked, 1));
    assertThat(items(bell(binh, ""))).hasSize(1);
    var chi = member("Chi");
    deliver(invitation(chi, 2));
    USERS.down = true;

    var lines = items(bell(binh, ""));

    assertThat(lines).hasSize(2);
    assertThat(lines.get(0).get("people").get(0).get("displayName").isNull()).isTrue();
    assertThat(name(lines.get(1))).isEqualTo("An");
    assertThat(unread(binh)).isEqualTo(2);
  }

  @Test
  void everyBadRequestCarriesACode() {
    var answers =
        List.of(
            call("GET", "/api/notifications?cursor=abc", binh.token()),
            call("PUT", "/api/notifications/abc/read", binh.token()),
            send("PUT", "/api/notifications/read-all", binh.token(), "{"),
            send("PUT", "/api/notifications/read-all", binh.token(), "{}"),
            send("PUT", "/api/presence/me", binh.token(), "{"));

    for (var answer : answers) {
      assertThat(answer.statusCode()).as(answer.body()).isEqualTo(400);
      assertThat(answer.headers().firstValue("Content-Type").orElse(""))
          .startsWith("application/problem+json");
      assertThat(json.readTree(answer.body()).path("code").asString(""))
          .as(answer.body())
          .isEqualTo("VALIDATION_FAILED");
    }
  }

  @Test
  void aRevokedSessionIsRefused() {
    String sid = UUID.randomUUID().toString();
    redis.opsForValue().set("revoked:sid:" + sid, "1", Duration.ofMinutes(1));

    assertThat(call("GET", "/api/notifications", sessionToken(binh.id(), sid)).statusCode())
        .isEqualTo(401);
  }

  @Test
  void cleansOnlyWhatIsTooOld() {
    for (int days : List.of(89, 90, 91)) {
      jdbc.update(
          "insert into notifications (recipient_id, kind, source_key, created_at)"
              + " values (?, 'FRIEND_REQUEST', ?, now() - make_interval(days => ?)"
              + " + interval '1 minute')",
          binh.id(),
          "ngày " + days,
          days);
    }
    for (int days : List.of(6, 8)) {
      jdbc.update(
          "insert into closed_requests values (?, now() - make_interval(days => ?))",
          UUID.randomUUID(),
          days);
      jdbc.update(
          "insert into pair_cutoffs values (?, ?, now() - make_interval(days => ?))",
          UUID.randomUUID(),
          UUID.randomUUID(),
          days);
    }

    cleanup.run();
    cleanup.run();

    assertThat(jdbc.queryForList("select source_key from notifications", String.class))
        .containsExactlyInAnyOrder("ngày 89", "ngày 90");
    assertThat(jdbc.queryForObject("select count(*) from closed_requests", Integer.class))
        .isEqualTo(1);
    assertThat(jdbc.queryForObject("select count(*) from pair_cutoffs", Integer.class))
        .isEqualTo(1);
  }

  private Event invitation(Member from, int second) {
    return requested(UUID.randomUUID(), from, binh, now.plusSeconds(second));
  }

  private HttpResponse<String> read(Member me, long id) {
    return call("PUT", "/api/notifications/" + id + "/read", me.token());
  }

  private HttpResponse<String> readAll(Member me, long upTo) {
    return send("PUT", "/api/notifications/read-all", me.token(), "{\"upTo\":" + upTo + "}");
  }

  private static String name(JsonNode line) {
    return line.get("people").get(0).get("displayName").asString();
  }
}
