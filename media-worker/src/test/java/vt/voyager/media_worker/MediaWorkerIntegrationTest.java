package vt.voyager.media_worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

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
import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import vt.voyager.media_worker.adapter.inbound.facade.MediaFacade;
import org.mockito.stubbing.Answer;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vt.voyager.media_worker.adapter.configuration.StorageConfig;
import vt.voyager.media_worker.adapter.configuration.StorageProperties;
import vt.voyager.media_worker.adapter.outbound.client.S3StorageAdapter;
import vt.voyager.media_worker.domain.port.ImageProcessorPort;
import vt.voyager.media_worker.domain.port.ObjectStoragePort;

/** TC-013, TC-014, TC-016 phía media-worker; RustFS, RabbitMQ và PostgreSQL thật. */
@SpringBootTest(
    properties = {
      "eureka.client.enabled=false",
      "voyager.outbox.poll-interval=200ms",
      "voyager.media.retry.delay=500ms",
      "voyager.media.retry.limit=8s"
    })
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
    // Test gọi thẳng facade để lại outbox chưa phát; đợi hết việc đang dở rồi mới dọn kết quả.
    // Hai lần liền để không sót message đang chuyển giữa hàng chờ và hàng việc.
    int[] quiet = {0};
    await(() -> (quiet[0] = idle() ? quiet[0] + 1 : 0) == 2);
    while (rabbit.receive("user.media-result.q") != null) {
      // bỏ kết quả của test trước
    }
    while (rabbit.receive("media.q.dlq") != null) {
      // và thư chết của test trước
    }
  }

  /** Xét hàng đợi trước outbox: worker ghi outbox xong mới ack. */
  private boolean idle() {
    try {
      // rabbitmqctl vì AMQP không cho biết số message chưa ack; "messages" gồm cả số đó.
      var queues =
          RABBIT.execInContainer(
              "rabbitmqctl", "-q", "list_queues", "name", "messages", "--no-table-headers");
      assertThat(queues.getExitCode()).as(queues.getStderr()).isZero();
      List<String> work =
          queues
              .getStdout()
              .lines()
              .filter(line -> line.startsWith("media.q\t") || line.startsWith("media.q.retry\t"))
              .toList();
      assertThat(work).hasSize(2);
      return work.stream().allMatch(line -> line.endsWith("\t0"))
          && jdbc.queryForObject(
                  "select count(*) from outbox_events where published_at is null", Integer.class)
              == 0;
    } catch (IOException | InterruptedException e) {
      throw new IllegalStateException(e);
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
    // File bị xoá trước khi transaction commit, nên dòng dữ liệu có thể còn trong chốc lát.
    await(
        () ->
            jdbc.queryForObject(
                    "select count(*) from media_assets where asset_id = ?::uuid",
                    Integer.class,
                    field(result, "assetId"))
                == 0);
  }

  @Test
  void sendsARequestThatKeepsFailingToTheDeadLetterQueue() {
    request(UUID.randomUUID(), UUID.randomUUID(), 1, "khong/co", "image/jpeg");

    Message dead = rabbit.receive("media.q.dlq", 30_000);

    assertThat(dead).isNotNull();
    // Nhận luôn kết quả để nó không lọt sang test sau.
    assertThat(result()).contains("PROCESSING_FAILED");
  }

  @MockitoSpyBean ObjectStoragePort objects;

  /** S-03: lỗi kéo dài hơn 3 giây cũ nhưng còn trong giới hạn. */
  @Test
  void publishesTheImageOnceWhenStorageComesBack() throws IOException {
    String key = upload(fixture("rotated.jpg"), "image/jpeg");
    storageDownFor(key);
    int before = publicObjects();

    request(UUID.randomUUID(), UUID.randomUUID(), 1, key, "image/jpeg");
    assertThat(rabbit.receive("user.media-result.q", 4000)).isNull();
    doCallRealMethod().when(objects).readUpload(key);

    assertThat(result()).contains("\"type\":\"media.ready\"");
    assertThat(rabbit.receive("user.media-result.q", 2000)).isNull();
    assertThat(rabbit.receive("media.q.dlq")).isNull();
    assertThat(publicObjects()).isEqualTo(before + 2);
  }

  @Test
  void tellsTheUserOnceAndKeepsTheMessageWhenStorageStaysDown() throws IOException {
    String key = upload(fixture("rotated.jpg"), "image/jpeg");
    storageDownFor(key);
    UUID user = UUID.randomUUID();
    long start = System.nanoTime();

    request(UUID.randomUUID(), user, 7, key, "image/jpeg");

    assertThat(result())
        .contains("\"type\":\"media.failed\"", "\"userId\":\"" + user + "\"")
        .contains("\"requestSeq\":7", "\"reason\":\"PROCESSING_FAILED\"");
    assertThat(System.nanoTime() - start).isGreaterThan(8_000_000_000L);
    assertThat(rabbit.receive("media.q.dlq", 5000)).isNotNull();
    assertThat(rabbit.receive("user.media-result.q", 2000)).isNull();
    assertThat(rabbit.receive("media.q.dlq")).isNull();
  }

  @Test
  void processesAnotherImageWhileTheFirstOneWaits() throws IOException {
    String broken = upload(fixture("rotated.jpg"), "image/jpeg");
    String healthy = upload(fixture("rotated.jpg"), "image/jpeg");
    storageDownFor(broken);
    UUID user = UUID.randomUUID();

    request(UUID.randomUUID(), UUID.randomUUID(), 1, broken, "image/jpeg");
    request(UUID.randomUUID(), user, 1, healthy, "image/jpeg");

    assertThat(result()).contains("media.ready", user.toString());
    assertThat(rabbit.receive("media.q.dlq")).as("ảnh đầu vẫn đang chờ").isNull();
    doCallRealMethod().when(objects).readUpload(broken);
    assertThat(result()).contains("media.ready");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "khong phai json",
        "{\"type\":\"media.upload.requested\",\"payload\":{}}",
        "{\"eventId\":\"sai\",\"type\":\"media.upload.requested\",\"payload\":{}}"
      })
  void deadLettersAMalformedMessageAtOnce(String body) {
    rabbit.send(
        "voyager.user",
        "media.upload.requested",
        new Message(body.getBytes(StandardCharsets.UTF_8)));

    assertThat(rabbit.receive("media.q.dlq", 2000)).isNotNull();
  }

  /** Lỗi sau khi đã lưu file, trước khi commit: lần thử lại không được thành việc rỗng. */
  @Test
  void retriesAfterTheCommitFailedWithTheFilesAlreadyStored() throws IOException {
    String key = upload(fixture("rotated.jpg"), "image/jpeg");
    UUID user = UUID.randomUUID();
    int before = publicObjects();
    rejectOutbox("media.ready");
    try {
      request(UUID.randomUUID(), user, 1, key, "image/jpeg");
      verify(objects, timeout(10_000).atLeast(3)).publish(any(), any());
      assertThat(rabbit.receive("user.media-result.q", 1000)).isNull();
    } finally {
      acceptOutbox();
    }

    assertThat(result()).contains("media.ready", user.toString());
    assertThat(rabbit.receive("user.media-result.q", 2000)).isNull();
    assertThat(publicObjects()).as("các lần thử ghi đè cùng khoá").isEqualTo(before + 2);
  }

  @Test
  void leavesNoFilesBehindWhenItGivesUpAfterTheUpload() throws IOException {
    String key = upload(fixture("rotated.jpg"), "image/jpeg");
    int before = publicObjects();
    rejectOutbox("media.ready");
    try {
      request(UUID.randomUUID(), UUID.randomUUID(), 1, key, "image/jpeg");
      assertThat(result()).contains("PROCESSING_FAILED");
      await(() -> publicObjects() == before);
    } finally {
      acceptOutbox();
    }
    assertThat(rabbit.receive("media.q.dlq", 5000)).isNotNull();
  }

  @Test
  void stillReportsTheFailureWhenTheFilesCannotBeRemoved() throws IOException {
    String key = upload(fixture("rotated.jpg"), "image/jpeg");
    storageDownFor(key);
    doThrow(SdkClientException.create("storage down")).when(objects).remove(any());

    request(UUID.randomUUID(), UUID.randomUUID(), 1, key, "image/jpeg");

    assertThat(result()).contains("PROCESSING_FAILED");
    assertThat(rabbit.receive("media.q.dlq", 5000)).isNotNull();
  }

  @Autowired MediaFacade facade;
  @MockitoSpyBean ImageProcessorPort processor;

  /** Lời gọi mạng và xử lý ảnh không được giữ kết nối database. */
  @Test
  void keepsNoTransactionOpenWhileProcessingOrCallingStorage() throws IOException {
    List<String> inside = new CopyOnWriteArrayList<>();
    Answer<Object> check =
        call -> {
          if (TransactionSynchronizationManager.isActualTransactionActive()) {
            inside.add(call.getMethod().getName());
          }
          return call.callRealMethod();
        };
    doAnswer(check).when(objects).readUpload(anyString());
    doAnswer(check).when(objects).publish(any(), any());
    doAnswer(check).when(objects).remove(any());
    doAnswer(check).when(processor).process(any());
    String key = upload(fixture("rotated.jpg"), "image/jpeg");
    UUID user = UUID.randomUUID();

    facade.process(UUID.randomUUID(), user, 1, key);
    facade.delete(UUID.randomUUID(), assetOf(user));
    facade.abandon(UUID.randomUUID(), UUID.randomUUID(), 1, key);

    assertThat(inside).isEmpty();
    verify(objects).readUpload(key);
    verify(processor).process(any());
  }

  /** Message giao lại sau khi ảnh đã bị xoá không được làm file sống lại. */
  @Test
  void doesNoWorkForARepeatedRequestEvenAfterTheAssetWasDeleted() throws IOException {
    String key = upload(fixture("rotated.jpg"), "image/jpeg");
    UUID user = UUID.randomUUID();
    UUID event = UUID.randomUUID();
    facade.process(event, user, 1, key);
    facade.delete(UUID.randomUUID(), assetOf(user));
    int after = publicObjects();

    facade.process(event, user, 1, key);
    facade.process(UUID.randomUUID(), user, 1, key);

    assertThat(publicObjects()).isEqualTo(after);
    verify(objects).readUpload(key);
  }

  private UUID assetOf(UUID user) {
    return jdbc.queryForObject(
        "select asset_id from media_assets where owner_id = ?", UUID.class, user);
  }

  /** Server nhận kết nối nhưng không bao giờ trả lời. */
  @Test
  void givesUpOnAnAttemptAgainstAStorageThatNeverAnswers() throws Exception {
    String broken = upload(fixture("rotated.jpg"), "image/jpeg");
    String healthy = upload(fixture("rotated.jpg"), "image/jpeg");
    UUID waiting = UUID.randomUUID();
    UUID other = UUID.randomUUID();
    try (var silent = new ServerSocket(0)) {
      var settings =
          new StorageProperties(
              "http://localhost:" + silent.getLocalPort(), "", "k", "s", "uploads", "media");
      S3Client client = ReflectionTestUtils.invokeMethod(new StorageConfig(), "s3Client", settings);
      var hanging = new S3StorageAdapter(client, settings);
      List<Long> attempts = new CopyOnWriteArrayList<>();
      doAnswer(
              call -> {
                long start = System.nanoTime();
                try {
                  return hanging.readUpload(broken);
                } finally {
                  attempts.add((System.nanoTime() - start) / 1_000_000);
                }
              })
          .when(objects)
          .readUpload(broken);

      request(UUID.randomUUID(), waiting, 1, broken, "image/jpeg");
      request(UUID.randomUUID(), other, 1, healthy, "image/jpeg");

      Message first = rabbit.receive("user.media-result.q", 25_000);
      System.out.println("Lần thử với storage im lặng (ms): " + attempts);
      assertThat(first).as("ảnh thứ hai vẫn được xử lý").isNotNull();
      assertThat(new String(first.getBody(), StandardCharsets.UTF_8))
          .contains("media.ready", other.toString());
      // Hai yêu cầu chạy cùng lúc, nên ảnh lành có thể xong trước khi lần thử kia hết hạn.
      await(() -> !attempts.isEmpty());
      assertThat(attempts).isNotEmpty().allMatch(millis -> millis < 17_000);
      doCallRealMethod().when(objects).readUpload(broken);
      // Lần thử lại: thành công, hoặc đã treo thêm một lần và hết hạn.
      assertThat(result()).contains(waiting.toString());
    }
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void givesOneResultAndOneAssetForTheSameRequestDeliveredTwiceAtOnce(boolean sameEvent)
      throws Exception {
    String key = upload(fixture("rotated.jpg"), "image/jpeg");
    try (var pool = Executors.newFixedThreadPool(2)) {
      for (int round = 0; round < 50; round++) {
        UUID first = UUID.randomUUID();
        UUID second = sameEvent ? first : UUID.randomUUID();
        UUID user = UUID.randomUUID();
        int before = publicObjects();
        var together = new CyclicBarrier(2);
        List<Callable<Void>> deliveries = new ArrayList<>();
        for (UUID event : new UUID[] {first, second}) {
          deliveries.add(
              () -> {
                together.await();
                facade.process(event, user, 1, key);
                return null;
              });
        }
        for (var done : pool.invokeAll(deliveries)) {
          done.get();
        }
        assertThat(results(user)).isOne();
        assertThat(publicObjects()).isEqualTo(before + 2);
        assertThat(status(endpoint() + "/voyager-media/" + assetOf(user) + "/512.jpg"))
            .isEqualTo(200);
        // Giữ bucket dưới mức một trang liệt kê.
        facade.delete(UUID.randomUUID(), assetOf(user));
      }
    }
  }

  private int results(UUID user) {
    return jdbc.queryForObject(
        "select count(*) from outbox_events where payload like ?", Integer.class, "%" + user + "%");
  }

  /** Database không ghi được lúc hết hạn: không được bỏ message. */
  @Test
  void keepsRetryingWhileTheFailureCannotBeRecorded() throws Exception {
    String key = upload(fixture("rotated.jpg"), "image/jpeg");
    storageDownFor(key);
    rejectOutbox("media.failed");
    try {
      request(UUID.randomUUID(), UUID.randomUUID(), 1, key, "image/jpeg");
      assertThat(rabbit.receive("media.q.dlq", 11_000)).isNull();
    } finally {
      acceptOutbox();
    }

    assertThat(result()).contains("PROCESSING_FAILED");
    assertThat(rabbit.receive("media.q.dlq", 5000)).isNotNull();
    assertThat(rabbit.receive("user.media-result.q", 2000)).isNull();
  }

  @Test
  void retriesAFailedDeleteAndReportsNothing() {
    UUID asset = UUID.randomUUID();
    doThrow(SdkClientException.create("storage down")).doCallRealMethod().when(objects).remove(asset);

    deliver("media.delete.requested", UUID.randomUUID(), "{\"assetId\":\"" + asset + "\"}");

    verify(objects, timeout(10_000).times(2)).remove(asset);
    assertThat(rabbit.receive("user.media-result.q", 1000)).isNull();
    assertThat(rabbit.receive("media.q.dlq")).isNull();
  }

  @Test
  void givesExactlyOneResultWhenGivingUpRacesWithASuccessfulAttempt() throws Exception {
    String key = upload(fixture("rotated.jpg"), "image/jpeg");
    try (var pool = Executors.newFixedThreadPool(2)) {
      for (int round = 0; round < 50; round++) {
        UUID event = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        int before = publicObjects();
        var together = new CyclicBarrier(2);
        Callable<Void> success = () -> {
          together.await();
          facade.process(event, user, 1, key);
          return null;
        };
        Callable<Void> abandon = () -> {
          together.await();
          facade.abandon(event, user, 1, key);
          return null;
        };
        for (var done : pool.invokeAll(List.of(success, abandon))) {
          done.get();
        }
        assertThat(results(user)).isOne();
        // Thành công thì còn đúng file của ảnh đó; bỏ cuộc thắng thì không còn file nào.
        List<UUID> assets =
            jdbc.queryForList(
                "select asset_id from media_assets where owner_id = ?", UUID.class, user);
        assertThat(publicObjects()).isEqualTo(before + 2 * assets.size());
        assets.forEach(asset -> facade.delete(UUID.randomUUID(), asset));
      }
    }
  }

  private void storageDownFor(String key) {
    doThrow(SdkClientException.create("storage down")).when(objects).readUpload(key);
  }

  private void rejectOutbox(String type) {
    jdbc.execute(
        "create or replace function reject_outbox() returns trigger language plpgsql as"
            + " $$ begin raise exception 'database down'; end $$");
    jdbc.execute(
        "create trigger reject_outbox before insert on outbox_events for each row when (new.type = '"
            + type
            + "') execute function reject_outbox()");
  }

  private void acceptOutbox() {
    jdbc.execute("drop trigger reject_outbox on outbox_events");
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
