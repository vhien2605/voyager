package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static vt.voyager.place_service.domain.value.CriteriaSet.HOTEL;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import tools.jackson.databind.JsonNode;
import vt.voyager.place_service.domain.value.PlaceCategory;

/** TC-015, FR-016: gỡ đánh giá. */
@TestPropertySource(properties = "voyager.outbox.poll-interval=300ms")
class ReviewModerationIntegrationTest extends ReviewTestSupport {

  @ServiceConnection
  static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4.1-management-alpine");

  static {
    RABBIT.start();
  }

  @Autowired RabbitTemplate rabbit;

  private JsonNode publish(Member author, UUID place) {
    var response = post(author, draft(place, HOTEL, 4));
    assertThat(response.statusCode()).isEqualTo(201);
    return body(response);
  }

  /** Mọi event phát ra {@code voyager.place} từ lúc gọi. */
  private String tap() {
    var admin = new RabbitAdmin(rabbit);
    var queue = new Queue("test.moderation." + UUID.randomUUID(), false);
    admin.declareExchange(new org.springframework.amqp.core.TopicExchange("voyager.place"));
    admin.declareQueue(queue);
    admin.declareBinding(
        new Binding(queue.getName(), Binding.DestinationType.QUEUE, "voyager.place", "#", null));
    return queue.getName();
  }

  private List<JsonNode> received(String queue) {
    var all = new ArrayList<JsonNode>();
    for (var message = rabbit.receive(queue, 2000);
        message != null;
        message = rabbit.receive(queue, 2000)) {
      all.add(json.readTree(message.getBody()));
    }
    return all;
  }

  @Test
  void goXoaHanTruDiemGhiLaiVaBaoDungMotLanVaoHangCuaChuong() {
    var queue = tap();
    var place = place(PlaceCategory.HOTEL);
    publish(member(), place);
    var author = member();
    var review = publish(author, place);
    var id = review.path("id").asString();
    vote(member(), id, "YES");
    jdbc.update(
        "insert into review_photos (id, owner_id, review_id, position, status, object_key,"
            + " asset_id, created_at) values (gen_random_uuid(), ?, ?::uuid, 0, 'READY', 'k', ?,"
            + " now())",
        author.id(), id, UUID.randomUUID());
    received(queue);
    rabbit.execute(channel -> channel.queuePurge("notification.review.q"));
    var moderator = staff("MODERATOR");
    // Đang chặn nhau vẫn gỡ được.
    USERS.block(moderator.id(), author.id());

    assertThat(outcome(remove(moderator, id, 0))).isEqualTo("204");

    assertThat(count("select count(*) from reviews where id = ?::uuid", id)).isZero();
    assertThat(count("select count(*) from review_helpful where review_id = ?::uuid", id)).isZero();
    assertThat(count("select count(*) from review_photos where review_id = ?::uuid", id)).isZero();
    assertRatingMatchesReviews(place);
    var record =
        jdbc.queryForMap("select * from review_removals where review_id = ?::uuid", id);
    assertThat(record.keySet())
        .containsExactlyInAnyOrder(
            "id", "review_id", "place_id", "moderator_id", "author_id", "removed_at");
    assertThat(record.get("moderator_id")).isEqualTo(moderator.id());
    assertThat(record.get("author_id")).isEqualTo(author.id());
    assertThat(record.get("place_id")).isEqualTo(place);

    var events = received(queue);
    assertThat(events.stream().map(e -> e.path("type").asString()))
        .containsExactlyInAnyOrder("review.removed", "media.delete.requested");
    var removed =
        events.stream()
            .filter(e -> e.path("type").asString().equals("review.removed"))
            .findFirst()
            .orElseThrow();
    var payload = removed.path("payload");
    assertThat(payload.propertyNames())
        .containsExactlyInAnyOrder("recipientId", "placeId", "placeName", "reviewAt");
    assertThat(payload.path("recipientId").asString()).isEqualTo(author.id().toString());
    assertThat(payload.path("placeId").asString()).isEqualTo(place.toString());
    assertThat(payload.path("placeName").asString()).isEqualTo("Nơi thử");
    assertThat(Instant.parse(payload.path("reviewAt").asString()))
        .isEqualTo(Instant.parse(review.path("createdAt").asString()));
    var bell = rabbit.receive("notification.review.q", 5000);
    assertThat(bell).isNotNull();
    assertThat(json.readTree(bell.getBody()).path("type").asString()).isEqualTo("review.removed");

    assertThat(outcome(remove(staff("ADMIN"), id, 0))).isEqualTo("404 REVIEW_UNAVAILABLE");
    assertThat(received(queue)).isEmpty();
  }

  @Test
  void quyenVaVersion() {
    var place = place(PlaceCategory.HOTEL);
    var author = member();
    var id = publish(author, place).path("id").asString();
    var moderator = staff("MODERATOR");

    assertThat(outcome(remove(author, id, 0))).isEqualTo("403 FORBIDDEN");
    assertThat(outcome(call("DELETE", "/api/moderation/reviews/" + id + "?version=0", null)))
        .isEqualTo("401 UNAUTHENTICATED");
    assertThat(
            outcome(call("DELETE", "/api/moderation/reviews/" + id, moderator.token())))
        .isEqualTo("400 VALIDATION_FAILED");
    assertThat(put(author, id, edit(0, HOTEL, 5)).statusCode()).isEqualTo(200);
    assertThat(outcome(remove(moderator, id, 0))).isEqualTo("409 VERSION_CONFLICT");

    // Vừa mất vai trò: phiên cũ bị thu hồi.
    var demoted = staff("MODERATOR");
    redis.opsForValue().set("revoked:user:" + demoted.id(), Instant.now().toString());
    assertThat(outcome(remove(demoted, id, 1))).isEqualTo("401 UNAUTHENTICATED");
    var docker = REDIS.getDockerClient();
    docker.pauseContainerCmd(REDIS.getContainerId()).exec();
    try {
      assertThat(outcome(remove(moderator, id, 1))).isEqualTo("503 DEPENDENCY_UNAVAILABLE");
    } finally {
      docker.unpauseContainerCmd(REDIS.getContainerId()).exec();
    }
    assertThat(count("select count(*) from review_removals where review_id = ?::uuid", id))
        .isZero();
    assertThat(outcome(remove(staff("SUPER_ADMIN"), id, 1))).isEqualTo("204");
    assertRatingMatchesReviews(place);
  }

  @Test
  void goDanhGiaDangAnKhongTruDiemHaiLanGoCuaMinhKhongBao() {
    var queue = tap();
    var place = place(PlaceCategory.HOTEL);
    publish(member(), place);
    var author = member();
    var hidden = publish(author, place).path("id").asString();
    jdbc.update("update reviews set hidden = true where id = ?::uuid", hidden);
    var rating =
        jdbc.queryForMap("select review_count, level_sum from place_ratings where place_id = ?", place);
    var moderator = staff("MODERATOR");

    assertThat(outcome(remove(moderator, hidden, 0))).isEqualTo("204");
    assertThat(
            jdbc.queryForMap(
                "select review_count, level_sum from place_ratings where place_id = ?", place))
        .isEqualTo(rating);
    received(queue);

    var own = publish(moderator, place).path("id").asString();
    assertThat(outcome(remove(moderator, own, 0))).isEqualTo("204");
    assertThat(received(queue)).isEmpty();
  }
}
