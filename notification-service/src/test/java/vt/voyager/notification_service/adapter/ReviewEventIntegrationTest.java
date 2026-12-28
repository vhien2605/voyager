package vt.voyager.notification_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import vt.voyager.notification_service.adapter.outbound.persistence.repository.NotificationRepositoryImpl;
import vt.voyager.notification_service.domain.value.NotificationKind;
import vt.voyager.notification_service.domain.value.UserId;

/** TC-016: event đánh giá bị gỡ của place-service qua exchange thật, đọc chuông qua API. */
class ReviewEventIntegrationTest extends PostEventTestSupport {
  private static final String QUEUE = "notification.review.q";

  private final UUID place = UUID.randomUUID();
  private final Instant reviewAt = Instant.now().minusSeconds(3600).truncatedTo(ChronoUnit.MILLIS);

  @Test
  void aRepeatedEventGivesOneUnreadLineThatNamesThePlaceAndNobodyElse() {
    var author = member("Người viết");
    var other = member("Người khác");
    var tab = open(author);
    var event = UUID.randomUUID();

    report(removed(event, author));
    report(removed(event, author));
    await(() -> processed() == 1 && ready(QUEUE) == 0);

    assertThat(lines(author)).hasSize(1);
    var line = lines(author).getFirst();
    assertThat(line.get("kind").asString()).isEqualTo("REVIEW_REMOVED");
    assertThat(line.get("placeId").asString()).isEqualTo(place.toString());
    assertThat(line.get("placeName").asString()).isEqualTo("Chùa Cầu");
    assertThat(line.get("contentKind").asString()).isEqualTo("REVIEW");
    assertThat(Instant.parse(line.get("contentAt").asString())).isEqualTo(reviewAt);
    assertThat(line.get("people").size()).isZero();
    assertThat(line.get("peopleCount").asInt()).isZero();
    assertThat(line.get("postId").isNull()).isTrue();
    assertThat(unread(author)).isEqualTo(1);
    assertThat(lines(other)).isEmpty();
    assertThat(unread(other)).isZero();
    await(() -> !tab.of("notification.created").isEmpty());
    assertThat(tab.of("notification.created").getFirst().get("data").get("placeId").asString())
        .isEqualTo(place.toString());

    read(author, line.get("id").asLong());
    assertThat(unread(author)).isZero();
  }

  @Test
  void aBrokenEventGoesToTheDeadLetterQueueWithoutBlockingTheNext() {
    var author = member("Người viết");
    rabbit.execute(channel -> channel.queuePurge(QUEUE + ".dlq"));

    publishReview("khong-phai-json");
    publishReview(
        envelope(UUID.randomUUID(), "{\"recipientId\":\"%s\"}".formatted(author.id())));
    report(removed(UUID.randomUUID(), author));

    await(() -> ready(QUEUE + ".dlq") == 2 && processed() == 1);
    assertThat(lines(author)).hasSize(1);
    rabbit.execute(channel -> channel.queuePurge(QUEUE + ".dlq"));
  }

  @Test
  void linesWrittenBeforeTheReviewColumnsStayReadable() {
    var source =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl() + (POSTGRES.getJdbcUrl().contains("?") ? "&" : "?")
                + "currentSchema=review_upgrade",
            POSTGRES.getUsername(),
            POSTGRES.getPassword());
    var old = new JdbcTemplate(source);
    old.execute("drop schema if exists review_upgrade cascade");
    var flyway = Flyway.configure().dataSource(source).schemas("review_upgrade");
    flyway.target("3").load().migrate();
    var me = UUID.randomUUID();
    old.update(
        "insert into notifications (recipient_id, kind, source_key, created_at, content_kind,"
            + " content_at) values (?, 'CONTENT_REMOVED', 'post:1', ?, 'POST', ?)",
        me,
        Timestamp.from(reviewAt),
        Timestamp.from(reviewAt));

    Flyway.configure().dataSource(source).schemas("review_upgrade").load().migrate();

    var bell =
        new NotificationRepositoryImpl(new NamedParameterJdbcTemplate(source))
            .page(new UserId(me), Long.MAX_VALUE, 10);
    assertThat(bell).hasSize(1);
    assertThat(bell.getFirst().kind()).isEqualTo(NotificationKind.CONTENT_REMOVED);
    assertThat(bell.getFirst().placeId()).isNull();
    assertThat(bell.getFirst().placeName()).isNull();
    old.execute("drop schema review_upgrade cascade");
  }

  private Event removed(UUID event, Member recipient) {
    return new Event(
        event,
        "review.removed",
        Instant.now(),
        "{\"recipientId\":\"%s\",\"placeId\":\"%s\",\"placeName\":\"Chùa Cầu\",\"reviewAt\":\"%s\"}"
            .formatted(recipient.id(), place, reviewAt));
  }

  private void report(Event event) {
    publishReview(envelope(event.id(), event.payload()));
  }

  private static String envelope(UUID event, String payload) {
    return "{\"eventId\":\"%s\",\"type\":\"review.removed\",\"version\":1,".formatted(event)
        + "\"occurredAt\":\"%s\",\"payload\":%s}".formatted(Instant.now(), payload);
  }

  private void publishReview(String body) {
    rabbit.send(
        "voyager.place",
        "review.removed",
        MessageBuilder.withBody(body.getBytes(StandardCharsets.UTF_8))
            .setContentType("application/json")
            .build());
  }
}
