package vt.voyager.media_worker;

import static org.assertj.core.api.Assertions.assertThat;
import static vt.voyager.media_worker.TestPictures.*;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;

/** TC-013: ảnh của đánh giá đi từ place-service; RustFS, RabbitMQ và PostgreSQL thật. */
@SpringBootTest(properties = {"eureka.client.enabled=false", "voyager.outbox.poll-interval=200ms"})
class PlacePhotoIntegrationTest {
  private static final String RESULTS = "place.media-result.q";

  @ServiceConnection
  static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres:16-alpine");

  @ServiceConnection
  static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4.1-management-alpine");

  static final GenericContainer<?> STORAGE =
      new GenericContainer<>("rustfs/rustfs:1.0.1")
          .withEnv("RUSTFS_ACCESS_KEY", "testaccess")
          .withEnv("RUSTFS_SECRET_KEY", "testsecret123")
          .withExposedPorts(9000)
          .waitingFor(Wait.forHttp("/health").forPort(9000));

  static {
    DATABASE.start();
    RABBIT.start();
    STORAGE.start();
  }

  @DynamicPropertySource
  static void storage(DynamicPropertyRegistry registry) {
    registry.add("voyager.storage.endpoint", PlacePhotoIntegrationTest::endpoint);
    registry.add("voyager.storage.public-url", PlacePhotoIntegrationTest::endpoint);
    registry.add("voyager.storage.access-key", () -> "testaccess");
    registry.add("voyager.storage.secret-key", () -> "testsecret123");
  }

  private static String endpoint() {
    return "http://localhost:" + STORAGE.getMappedPort(9000);
  }

  @Autowired S3Client storage;
  @Autowired RabbitTemplate rabbit;

  @Test
  void answersPlaceServiceOnItsOwnQueueAndDeletesWhatItAsksFor() {
    UUID attachment = UUID.randomUUID();

    requestPicture(attachment, upload(photo("jpg", 600, 400, 6), "image/jpeg"));
    String ready = result();

    assertThat(ready)
        .contains("\"type\":\"media.attachment.ready\"", attachment.toString())
        .doesNotContain("requester");
    UUID asset = UUID.fromString(assetId(ready));
    PictureProcessorTest.assertNoMetadata(
        storage
            .getObjectAsBytes(b -> b.bucket("voyager-chat").key(asset + "/2048.jpg"))
            .asByteArray());

    UUID refused = UUID.randomUUID();
    requestPicture(refused, upload(ascii("%PDF-1.7"), "image/jpeg"));
    assertThat(result())
        .contains("\"type\":\"media.attachment.failed\"", refused.toString());
    for (String other : new String[] {"community.media-result.q", "messaging.media-result.q"}) {
      assertThat(rabbit.receive(other, 1000)).as(other).isNull();
    }

    send("media.delete.requested", "{\"assetId\":\"" + asset + "\"}");
    await(() -> filesOf(asset) == 0);
    assertThat(rabbit.receive("media.q.dlq")).isNull();
  }

  private void requestPicture(UUID attachment, String key) {
    send(
        "media.attachment.image.requested",
        "{\"attachmentId\":\"%s\",\"ownerId\":\"%s\",\"objectKey\":\"%s\"}"
            .formatted(attachment, UUID.randomUUID(), key));
  }

  private void send(String type, String payload) {
    String envelope =
        "{\"eventId\":\"%s\",\"type\":\"%s\",\"version\":1,".formatted(UUID.randomUUID(), type)
            + "\"occurredAt\":\"2026-12-29T00:00:00Z\",\"source\":\"place-service\","
            + "\"payload\":"
            + payload
            + "}";
    rabbit.send("voyager.place", type, new Message(envelope.getBytes(StandardCharsets.UTF_8)));
  }

  private String result() {
    Message message = rabbit.receive(RESULTS, 20_000);
    assertThat(message).as("kết quả cho place-service").isNotNull();
    return new String(message.getBody(), StandardCharsets.UTF_8);
  }

  private static String assetId(String json) {
    var matcher = Pattern.compile("\"assetId\":\"([^\"]+)\"").matcher(json);
    assertThat(matcher.find()).as(json).isTrue();
    return matcher.group(1);
  }

  private String upload(byte[] content, String type) {
    String key = "a/" + UUID.randomUUID();
    storage.putObject(
        b -> b.bucket("voyager-uploads").key(key).contentType(type),
        RequestBody.fromBytes(content));
    return key;
  }

  private int filesOf(UUID asset) {
    return storage
        .listObjectsV2(b -> b.bucket("voyager-chat").prefix(asset + "/"))
        .contents()
        .size();
  }

  private static void await(BooleanSupplier condition) {
    long deadline = System.nanoTime() + 20_000_000_000L;
    while (!condition.getAsBoolean()) {
      assertThat(System.nanoTime()).isLessThan(deadline);
      try {
        Thread.sleep(100);
      } catch (InterruptedException e) {
        throw new IllegalStateException(e);
      }
    }
  }
}
