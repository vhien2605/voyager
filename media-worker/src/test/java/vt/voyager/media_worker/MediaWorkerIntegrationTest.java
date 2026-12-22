package vt.voyager.media_worker;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;

/** TC-013, TC-014, TC-016 phía media-worker; RustFS, RabbitMQ và PostgreSQL thật. */
@SpringBootTest(
    properties = {"eureka.client.enabled=false", "voyager.outbox.poll-interval=200ms"})
class MediaWorkerIntegrationTest {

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
    registry.add("voyager.storage.endpoint", MediaWorkerIntegrationTest::endpoint);
    registry.add("voyager.storage.public-url", MediaWorkerIntegrationTest::endpoint);
    registry.add("voyager.storage.access-key", () -> "testaccess");
    registry.add("voyager.storage.secret-key", () -> "testsecret123");
  }

  private static String endpoint() {
    return "http://localhost:" + STORAGE.getMappedPort(9000);
  }

  @Autowired S3Client storage;
  @Autowired RabbitTemplate rabbit;
  @Autowired JdbcTemplate jdbc;

  private final HttpClient http = HttpClient.newHttpClient();

  @BeforeEach
  void drain() {
    while (rabbit.receive("user.media-result.q") != null) {
      // bỏ kết quả của test trước
    }
  }

  @ParameterizedTest
  @CsvSource({"rotated.jpg, image/jpeg", "rotated.png, image/png", "rotated.webp, image/webp"})
  void turnsAValidPictureIntoTwoUprightJpegsWithoutMetadata(String file, String type)
      throws IOException {
    UUID user = UUID.randomUUID();
    String key = upload(fixture(file), type);

    request(UUID.randomUUID(), user, 1, key, type);
    String result = result();

    assertThat(result).contains("\"type\":\"media.ready\"", "\"userId\":\"" + user + "\"");
    assertThat(result).contains("\"requestSeq\":1");
    for (var variant : new String[][] {{"url512", "512"}, {"url128", "128"}}) {
      byte[] jpeg = download(field(result, variant[0]));
      BufferedImage image = ImageIO.read(new ByteArrayInputStream(jpeg));
      int size = Integer.parseInt(variant[1]);
      assertThat(new int[] {image.getWidth(), image.getHeight()}).containsExactly(size, size);
      // Ảnh gốc trái đỏ, phải xanh, EXIF bảo xoay 90 độ: phải thành trên đỏ, dưới xanh.
      assertThat(new Color(image.getRGB(size / 2, size / 8)).getRed()).isGreaterThan(180);
      assertThat(new Color(image.getRGB(size / 2, size * 7 / 8)).getBlue()).isGreaterThan(180);
      assertThat(new String(jpeg, StandardCharsets.ISO_8859_1)).doesNotContain("Exif");
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"pdf", "truncated", "huge", "gif"})
  void reportsAFailureAndPublishesNothingForABadFile(String kind) throws IOException {
    UUID user = UUID.randomUUID();
    int before = publicObjects();
    String key = upload(badFile(kind), "image/jpeg");

    request(UUID.randomUUID(), user, 3, key, "image/jpeg");
    String result = result();

    assertThat(result)
        .contains("\"type\":\"media.failed\"", "\"requestSeq\":3", "\"reason\":\"INVALID_IMAGE\"");
    assertThat(publicObjects()).isEqualTo(before);
  }

  @Test
  void handlesARepeatedRequestOnlyOnce() throws IOException {
    UUID user = UUID.randomUUID();
    UUID event = UUID.randomUUID();
    String key = upload(fixture("rotated.jpg"), "image/jpeg");
    int before = publicObjects();

    request(event, user, 1, key, "image/jpeg");
    result();
    request(event, user, 1, key, "image/jpeg");
    request(UUID.randomUUID(), user, 1, key, "image/jpeg");

    assertThat(rabbit.receive("user.media-result.q", 2000)).isNull();
    assertThat(publicObjects()).isEqualTo(before + 2);
  }

  @Autowired RabbitListenerEndpointRegistry listeners;

  @Test
  void processesARequestSentWhileTheWorkerWasStopped() throws IOException {
    String key = upload(fixture("rotated.jpg"), "image/jpeg");
    listeners.stop();
    try {
      request(UUID.randomUUID(), UUID.randomUUID(), 1, key, "image/jpeg");
      assertThat(rabbit.receive("user.media-result.q", 2000)).isNull();
    } finally {
      listeners.start();
    }

    assertThat(result()).contains("\"type\":\"media.ready\"");
    assertThat(rabbit.receive("user.media-result.q", 2000)).isNull();
  }

  @Test
  void deletesAnAssetWhenAsked() throws IOException {
    String key = upload(fixture("rotated.jpg"), "image/jpeg");
    request(UUID.randomUUID(), UUID.randomUUID(), 1, key, "image/jpeg");
    String result = result();
    String url = field(result, "url512");

    deliver("media.delete.requested", UUID.randomUUID(),
        "{\"assetId\":\"" + field(result, "assetId") + "\"}");
    deliver("media.delete.requested", UUID.randomUUID(),
        "{\"assetId\":\"" + UUID.randomUUID() + "\"}");

    await(() -> status(url) == 404);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from media_assets where asset_id = ?::uuid",
                Integer.class,
                field(result, "assetId")))
        .isZero();
  }

  @Test
  void sendsARequestThatKeepsFailingToTheDeadLetterQueue() {
    request(UUID.randomUUID(), UUID.randomUUID(), 1, "khong/co", "image/jpeg");

    Message dead = rabbit.receive("media.q.dlq", 30_000);

    assertThat(dead).isNotNull();
  }

  @Test
  void keepsUploadsPrivateAndExpiresThemAfterADay() throws IOException {
    String key = upload(fixture("rotated.jpg"), "image/jpeg");

    assertThat(status(endpoint() + "/voyager-uploads/" + key)).isEqualTo(403);
    assertThat(status(endpoint() + "/voyager-media")).isEqualTo(403);
    var rules = storage.getBucketLifecycleConfiguration(b -> b.bucket("voyager-uploads")).rules();
    assertThat(rules).singleElement().extracting(rule -> rule.expiration().days()).isEqualTo(1);
  }

  private byte[] badFile(String kind) throws IOException {
    return switch (kind) {
      case "pdf" -> "%PDF-1.7\n1 0 obj << >> endobj".getBytes(StandardCharsets.US_ASCII);
      case "truncated" -> {
        byte[] whole = encode(noise(600, 600), "jpg");
        yield Arrays.copyOf(whole, whole.length / 3);
      }
      case "huge" -> encode(new BufferedImage(5001, 5000, BufferedImage.TYPE_BYTE_BINARY), "png");
      default -> encode(noise(10, 10), "gif");
    };
  }

  private static BufferedImage noise(int width, int height) {
    var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    var random = new java.util.Random(1);
    for (int x = 0; x < width; x++) {
      for (int y = 0; y < height; y++) {
        image.setRGB(x, y, random.nextInt());
      }
    }
    return image;
  }

  private static byte[] encode(BufferedImage image, String format) throws IOException {
    var out = new ByteArrayOutputStream();
    ImageIO.write(image, format, out);
    return out.toByteArray();
  }

  private byte[] fixture(String name) throws IOException {
    try (var in = getClass().getResourceAsStream("/images/" + name)) {
      return in.readAllBytes();
    }
  }

  private String upload(byte[] content, String type) {
    String key = "u/" + UUID.randomUUID();
    storage.putObject(
        b -> b.bucket("voyager-uploads").key(key).contentType(type),
        RequestBody.fromBytes(content));
    return key;
  }

  private int publicObjects() {
    return storage.listObjectsV2(b -> b.bucket("voyager-media")).contents().size();
  }

  private void request(UUID event, UUID user, long seq, String key, String type) {
    deliver(
        "media.upload.requested",
        event,
        "{\"userId\":\"%s\",\"requestSeq\":%d,\"objectKey\":\"%s\",\"contentType\":\"%s\"}"
            .formatted(user, seq, key, type));
  }

  private void deliver(String type, UUID event, String payload) {
    String envelope =
        "{\"eventId\":\"%s\",\"type\":\"%s\",\"version\":1,"
                .formatted(event, type)
            + "\"occurredAt\":\"2026-12-23T00:00:00Z\",\"payload\":"
            + payload
            + "}";
    rabbit.send("voyager.user", type, new Message(envelope.getBytes(StandardCharsets.UTF_8)));
  }

  private String result() {
    Message message = rabbit.receive("user.media-result.q", 20_000);
    assertThat(message).as("kết quả từ worker").isNotNull();
    return new String(message.getBody(), StandardCharsets.UTF_8);
  }

  private byte[] download(String url) {
    var response = get(url);
    assertThat(response.statusCode()).isEqualTo(200);
    return response.body();
  }

  private int status(String url) {
    return get(url).statusCode();
  }

  private HttpResponse<byte[]> get(String url) {
    try {
      return http.send(
          HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofByteArray());
    } catch (IOException | InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  private static void await(java.util.function.BooleanSupplier condition) {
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

  private static String field(String json, String name) {
    var matcher = Pattern.compile("\"" + name + "\":\"([^\"]+)\"").matcher(json);
    assertThat(matcher.find()).as("%s trong %s", name, json).isTrue();
    return matcher.group(1);
  }
}
