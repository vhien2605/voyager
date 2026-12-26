package vt.voyager.media_worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static vt.voyager.media_worker.TestPictures.*;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import vt.voyager.media_worker.adapter.inbound.facade.MediaFacade;
import vt.voyager.media_worker.domain.value.Requester;
import vt.voyager.media_worker.domain.exception.ProcessingStoppedException;
import vt.voyager.media_worker.domain.port.ImageProcessorPort;
import vt.voyager.media_worker.domain.port.ObjectStoragePort;

/** TC-021, TC-024 phần media-worker; RustFS, RabbitMQ và PostgreSQL thật. */
@SpringBootTest(
    properties = {
      "eureka.client.enabled=false",
      "voyager.outbox.poll-interval=200ms",
      "voyager.media.retry.delay=500ms",
      "voyager.media.retry.limit=8s"
    })
@ExtendWith(OutputCaptureExtension.class)
class AttachmentIntegrationTest {
  private static final String RESULTS = "community.media-result.q";
  private static final String MESSAGING_RESULTS = "messaging.media-result.q";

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
    registry.add("voyager.storage.endpoint", AttachmentIntegrationTest::endpoint);
    registry.add("voyager.storage.public-url", AttachmentIntegrationTest::endpoint);
    registry.add("voyager.storage.access-key", () -> "testaccess");
    registry.add("voyager.storage.secret-key", () -> "testsecret123");
  }

  private static String endpoint() {
    return "http://localhost:" + STORAGE.getMappedPort(9000);
  }

  @Autowired S3Client storage;
  @Autowired RabbitTemplate rabbit;
  @Autowired JdbcTemplate jdbc;
  @Autowired MediaFacade facade;
  @Autowired RabbitListenerEndpointRegistry listeners;
  @MockitoSpyBean ObjectStoragePort objects;
  @MockitoSpyBean ImageProcessorPort processor;

  @BeforeEach
  void drain() {
    int[] quiet = {0};
    await(() -> (quiet[0] = idle() ? quiet[0] + 1 : 0) == 2);
    while (rabbit.receive(RESULTS) != null) {
      // bỏ kết quả của test trước
    }
    while (rabbit.receive("media.q.dlq") != null) {
      // và thư chết của test trước
    }
  }

  private boolean idle() {
    try {
      var queues =
          RABBIT.execInContainer(
              "rabbitmqctl", "-q", "list_queues", "name", "messages", "--no-table-headers");
      assertThat(queues.getExitCode()).as(queues.getStderr()).isZero();
      return queues
              .getStdout()
              .lines()
              .filter(line -> line.startsWith("media.q\t") || line.startsWith("media.q.retry\t"))
              .allMatch(line -> line.endsWith("\t0"))
          && jdbc.queryForObject(
                  "select count(*) from outbox_events where published_at is null", Integer.class)
              == 0;
    } catch (IOException | InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  @ParameterizedTest
  @CsvSource({"jpg, image/jpeg", "png, image/png", "webp, image/webp"})
  void storesThreePrivatePicturesReportsTheirSizeAndRemovesTheOriginal(String format, String type) {
    String key = upload(photo(format, 600, 400, 6), type);
    UUID attachment = UUID.randomUUID();

    request(UUID.randomUUID(), attachment, key);
    String result = result();

    assertThat(result)
        .contains("\"type\":\"media.attachment.ready\"")
        .contains("\"attachmentId\":\"" + attachment + "\"")
        .contains("\"width\":400", "\"height\":600", "\"durationMs\":null");
    UUID asset = UUID.fromString(field(result, "assetId"));
    await(() -> !uploaded(key));
    for (String variant : new String[] {"2048", "1080", "480"}) {
      String path = asset + "/" + variant + ".jpg";
      var object = storage.getObjectAsBytes(b -> b.bucket("voyager-chat").key(path));
      assertThat(object.response().contentType()).isEqualTo("image/jpeg");
      assertThat(object.response().cacheControl()).isEqualTo("private, max-age=600, immutable");
      assertThat(corners(read(object.asByteArray()))).isEqualTo(UPRIGHT[5]);
      PictureProcessorTest.assertNoMetadata(object.asByteArray());
      assertThat(status(endpoint() + "/voyager-chat/" + path)).isEqualTo(403);
    }
    assertThat(status(endpoint() + "/voyager-chat")).isEqualTo(403);
    var row =
        jdbc.queryForMap("select * from media_assets where asset_id = ?", asset);
    assertThat(row).containsEntry("kind", "IMAGE").containsEntry("attachment_id", attachment);
    assertThat(row.get("request_seq")).isNull();
  }

  @ParameterizedTest
  @CsvSource({"pdf, INVALID_FILE", "cmyk, INVALID_FILE", "huge, TOO_MANY_PIXELS"})
  void reportsTheCodeForARefusedFileAndRemovesIt(String kind, String code) {
    byte[] file =
        switch (kind) {
          case "pdf" -> ascii("%PDF-1.7\n1 0 obj << >> endobj");
          case "cmyk" -> resource("cmyk.jpg");
          default ->
              encode(
                  new java.awt.image.BufferedImage(
                      8000, 6625, java.awt.image.BufferedImage.TYPE_BYTE_BINARY),
                  "png");
        };
    String key = upload(file, "image/jpeg");
    int before = chatObjects();
    UUID attachment = UUID.randomUUID();

    request(UUID.randomUUID(), attachment, key);

    assertThat(result())
        .contains("\"type\":\"media.attachment.failed\"", "\"code\":\"" + code + "\"")
        .contains(attachment.toString());
    await(() -> !uploaded(key));
    assertThat(chatObjects()).isEqualTo(before);
    assertThat(rabbit.receive("media.q.dlq")).isNull();
  }

  @Test
  void givesOneResultForARepeatedEventAndForASecondEventOfTheSameAttachment() {
    String key = upload(photo("jpg", 600, 400, 1), "image/jpeg");
    UUID event = UUID.randomUUID();
    UUID attachment = UUID.randomUUID();
    int before = chatObjects();

    request(event, attachment, key);
    result();
    request(event, attachment, key);
    request(UUID.randomUUID(), attachment, key);

    assertThat(rabbit.receive(RESULTS, 2000)).isNull();
    assertThat(rabbit.receive("media.q.dlq")).isNull();
    assertThat(chatObjects()).isEqualTo(before + 3);
    assertThat(uploaded(key)).isFalse();
  }

  /** Chết sau khi ghi mà chưa xoá file gốc: lần giao lại dọn nốt. */
  @Test
  void removesTheOriginalOnRedeliveryWhenTheFirstRunStoppedAfterRecording() {
    String key = upload(photo("jpg", 600, 400, 1), "image/jpeg");
    UUID event = UUID.randomUUID();
    UUID attachment = UUID.randomUUID();
    doThrow(SdkClientException.create("storage down"))
        .doCallRealMethod()
        .when(objects)
        .removeUpload(key);

    facade.processAttachment(event, attachment, UUID.randomUUID(), key, Requester.COMMUNITY_SERVICE);
    assertThat(uploaded(key)).isTrue();
    facade.processAttachment(event, attachment, UUID.randomUUID(), key, Requester.COMMUNITY_SERVICE);

    assertThat(uploaded(key)).isFalse();
    assertThat(result()).contains("media.attachment.ready");
    assertThat(rabbit.receive(RESULTS, 1000)).isNull();
  }

  /** Lần giao thứ hai đọc file gốc đúng lúc lần đầu vừa xoá: không lỗi, không thử lại. */
  @Test
  void treatsAMissingOriginalAsDoneWhenAnotherDeliveryRecordedMeanwhile() {
    String key = upload(photo("jpg", 600, 400, 1), "image/jpeg");
    UUID event = UUID.randomUUID();
    UUID attachment = UUID.randomUUID();
    UUID owner = UUID.randomUUID();
    doAnswer(
            call -> {
              doCallRealMethod().when(objects).readUpload(key);
              facade.processAttachment(event, attachment, owner, key, Requester.COMMUNITY_SERVICE);
              throw NoSuchKeyException.builder().message("gone").build();
            })
        .when(objects)
        .readUpload(key);

    facade.processAttachment(event, attachment, owner, key, Requester.COMMUNITY_SERVICE);

    assertThat(results(attachment)).isOne();
    result();
  }

  /** TC-021, ràng buộc tranh chấp: hai lần giao cùng lúc. */
  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void givesOneAssetAndOneResultForTwoDeliveriesAtOnce(boolean sameEvent) throws Exception {
    byte[] file = photo("jpg", 64, 48, 1);
    try (var pool = Executors.newFixedThreadPool(2)) {
      for (int round = 0; round < 50; round++) {
        String key = upload(file, "image/jpeg");
        UUID first = UUID.randomUUID();
        UUID second = sameEvent ? first : UUID.randomUUID();
        UUID attachment = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        int before = chatObjects();
        var together = new CyclicBarrier(2);
        List<Callable<Void>> deliveries = new ArrayList<>();
        for (UUID event : new UUID[] {first, second}) {
          deliveries.add(
              () -> {
                together.await();
                try {
                  facade.processAttachment(event, attachment, owner, key, Requester.COMMUNITY_SERVICE);
                } catch (NoSuchKeyException e) {
                  // Event khác, file gốc vừa bị xoá mà chưa kịp thấy kết quả: listener thử lại.
                  facade.processAttachment(event, attachment, owner, key, Requester.COMMUNITY_SERVICE);
                }
                return null;
              });
        }
        for (var done : pool.invokeAll(deliveries)) {
          done.get();
        }
        assertThat(results(attachment)).isOne();
        UUID asset =
            jdbc.queryForObject(
                "select asset_id from media_assets where attachment_id = ?",
                UUID.class,
                attachment);
        assertThat(chatObjects()).isEqualTo(before + 3);
        assertThat(exists("voyager-chat", asset + "/2048.jpg")).isTrue();
        assertThat(uploaded(key)).isFalse();
        facade.delete(UUID.randomUUID(), asset);
      }
    }
  }

  @Test
  void givesExactlyOneResultWhenGivingUpRacesWithASuccessfulAttempt() throws Exception {
    byte[] file = photo("jpg", 64, 48, 1);
    try (var pool = Executors.newFixedThreadPool(2)) {
      for (int round = 0; round < 50; round++) {
        String key = upload(file, "image/jpeg");
        UUID event = UUID.randomUUID();
        UUID attachment = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        int before = chatObjects();
        var together = new CyclicBarrier(2);
        Callable<Void> success =
            () -> {
              together.await();
              facade.processAttachment(event, attachment, owner, key, Requester.COMMUNITY_SERVICE);
              return null;
            };
        Callable<Void> abandon =
            () -> {
              together.await();
              facade.abandonAttachment(event, attachment, owner, key, Requester.COMMUNITY_SERVICE);
              return null;
            };
        for (var done : pool.invokeAll(List.of(success, abandon))) {
          done.get();
        }
        assertThat(results(attachment)).isOne();
        var assets =
            jdbc.queryForList(
                "select asset_id from media_assets where attachment_id = ?",
                UUID.class,
                attachment);
        assertThat(chatObjects()).isEqualTo(before + 3 * assets.size());
        assets.forEach(asset -> facade.delete(UUID.randomUUID(), asset));
      }
    }
  }

  /** TC-024: RustFS lỗi thì thử có giới hạn, sau đó báo lỗi; trước đó file gốc còn nguyên. */
  @Test
  void retriesWhileStorageIsDownThenReportsAProcessingFailure(CapturedOutput log) {
    String key = upload(photo("jpg", 600, 400, 1), "image/jpeg");
    doThrow(SdkClientException.create("storage down")).when(objects).readUpload(key);
    UUID attachment = UUID.randomUUID();
    long start = System.nanoTime();

    request(UUID.randomUUID(), attachment, key);
    assertThat(rabbit.receive(RESULTS, 4000)).isNull();
    assertThat(uploaded(key)).isTrue();
    assertThat(result())
        .contains("\"type\":\"media.attachment.failed\"", "\"code\":\"PROCESSING_FAILED\"")
        .contains(attachment.toString());

    assertThat(System.nanoTime() - start).isGreaterThan(8_000_000_000L);
    assertThat(rabbit.receive("media.q.dlq", 5000)).isNotNull();
    assertThat(rabbit.receive(RESULTS, 2000)).isNull();
    assertThat(uploaded(key)).isTrue();
    assertThat(log.getAll()).doesNotContain(key);
  }

  @Test
  void succeedsWhenStorageComesBack() {
    String key = upload(photo("jpg", 600, 400, 1), "image/jpeg");
    doThrow(SdkClientException.create("storage down")).when(objects).publishPicture(any(), any());

    request(UUID.randomUUID(), UUID.randomUUID(), key);
    assertThat(rabbit.receive(RESULTS, 3000)).isNull();
    doCallRealMethod().when(objects).publishPicture(any(), any());

    assertThat(result()).contains("media.attachment.ready");
    assertThat(rabbit.receive(RESULTS, 2000)).isNull();
  }

  @Test
  void deletesEveryPictureSizeAndIgnoresARepeatedOrUnknownDelete() {
    String key = upload(photo("jpg", 600, 400, 1), "image/jpeg");
    request(UUID.randomUUID(), UUID.randomUUID(), key);
    UUID asset = UUID.fromString(field(result(), "assetId"));
    UUID delete = UUID.randomUUID();

    delete(delete, asset);
    delete(delete, asset);
    delete(UUID.randomUUID(), asset);
    delete(UUID.randomUUID(), UUID.randomUUID());

    await(() -> filesOf(asset) == 0);
    await(
        () ->
            jdbc.queryForObject(
                    "select count(*) from media_assets where asset_id = ?", Integer.class, asset)
                == 0);
    await(this::idle);
    assertThat(rabbit.receive("media.q.dlq")).isNull();
  }

  /** Ảnh của tin nhắn gửi trước M17 không có 1080.jpg. */
  @Test
  void deletesAnOlderPictureThatHasNoMiddleSize() {
    UUID asset = UUID.randomUUID();
    for (String size : new String[] {"2048", "480"}) {
      storage.putObject(
          b -> b.bucket("voyager-chat").key(asset + "/" + size + ".jpg"),
          RequestBody.fromBytes(new byte[] {1}));
    }

    delete(UUID.randomUUID(), asset);

    await(() -> filesOf(asset) == 0);
    await(this::idle);
    assertThat(rabbit.receive("media.q.dlq")).isNull();
  }

  @Test
  void keepsNoTransactionOpenWhileProcessingOrCallingStorage() {
    List<String> inside = new CopyOnWriteArrayList<>();
    org.mockito.stubbing.Answer<Object> check =
        call -> {
          if (TransactionSynchronizationManager.isActualTransactionActive()) {
            inside.add(call.getMethod().getName());
          }
          return call.callRealMethod();
        };
    String key = upload(photo("jpg", 600, 400, 1), "image/jpeg");
    doAnswer(check).when(objects).readUpload(key);
    doAnswer(check).when(objects).publishPicture(any(), any());
    doAnswer(check).when(objects).removeUpload(key);
    doAnswer(check).when(objects).remove(any());
    doAnswer(check).when(processor).processPicture(any());

    facade.processAttachment(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), key, Requester.COMMUNITY_SERVICE);

    assertThat(inside).isEmpty();
    org.mockito.Mockito.verify(objects).removeUpload(key);
    result();
  }

  /** Bản trước vẫn đọc ghi được dòng ảnh đại diện sau V2. */
  @Test
  void lettingThePreviousVersionKeepWritingAvatarRows() {
    Flyway.configure()
        .dataSource(DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword())
        .schemas("upgrade")
        .target("1")
        .load()
        .migrate();
    String insert =
        "insert into upgrade.media_assets (asset_id, owner_id, request_seq, created_at)"
            + " values (?, ?, ?, now())";
    UUID before = UUID.randomUUID();
    jdbc.update(insert, before, UUID.randomUUID(), 1);

    Flyway.configure()
        .dataSource(DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword())
        .schemas("upgrade")
        .load()
        .migrate();
    UUID after = UUID.randomUUID();
    jdbc.update(insert, after, UUID.randomUUID(), 2);

    assertThat(
            jdbc.queryForList(
                "select kind from upgrade.media_assets where asset_id in (?, ?)",
                String.class,
                before,
                after))
        .containsExactly("AVATAR", "AVATAR");
  }

  @ParameterizedTest
  @CsvSource({
    "AVATAR, , ",
    "IMAGE, 1, ",
  })
  void refusesARowWithoutTheFieldItsKindNeeds(String kind, Long seq, UUID attachment) {
    assertThat(
            org.assertj.core.api.Assertions.catchThrowable(
                () ->
                    jdbc.update(
                        "insert into media_assets"
                            + " (asset_id, owner_id, kind, request_seq, attachment_id, created_at)"
                            + " values (gen_random_uuid(), gen_random_uuid(), ?, ?, ?, now())",
                        kind,
                        seq,
                        attachment)))
        .hasMessageContaining("media_assets_kind_fields");
  }

  /** TC-004: kết quả chỉ về đúng service đã xin. */
  @Test
  void answersMessagingServiceOnItsOwnQueueWithTheSameTypes() {
    String key = upload(photo("jpg", 600, 400, 1), "image/jpeg");
    UUID attachment = UUID.randomUUID();

    requestFrom("messaging-service", attachment, key);
    String ready = messagingResult();

    assertThat(ready)
        .contains("\"type\":\"media.attachment.ready\"", attachment.toString())
        .doesNotContain("requester");
    UUID refused = UUID.randomUUID();
    requestFrom("messaging-service", refused, upload(ascii("%PDF-1.7"), "image/jpeg"));
    assertThat(messagingResult())
        .contains("\"type\":\"media.attachment.failed\"", refused.toString());
    assertThat(rabbit.receive(RESULTS, 1000)).isNull();

    UUID asset = UUID.fromString(field(ready, "assetId"));
    send(
        "voyager.messaging",
        "media.delete.requested",
        "messaging-service",
        UUID.randomUUID(),
        "{\"assetId\":\"" + asset + "\"}");
    await(() -> filesOf(asset) == 0);
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = "community-service")
  void answersCommunityServiceWhenItAsksOrNobodyIsNamed(String source) {
    UUID attachment = UUID.randomUUID();

    requestFrom(source, attachment, upload(photo("jpg", 600, 400, 1), "image/jpeg"));

    assertThat(result()).contains("media.attachment.ready", attachment.toString());
    assertThat(rabbit.receive(MESSAGING_RESULTS, 1000)).isNull();
  }

  @Test
  void deadLettersARequestFromAnUnknownSourceWithoutProcessingIt(CapturedOutput log) {
    String key = upload(photo("jpg", 600, 400, 1), "image/jpeg");
    int before = chatObjects();

    requestFrom("trip-service", UUID.randomUUID(), key);

    assertThat(rabbit.receive("media.q.dlq", 10_000)).isNotNull();
    assertThat(rabbit.receive(RESULTS, 1000)).isNull();
    assertThat(rabbit.receive(MESSAGING_RESULTS, 1000)).isNull();
    assertThat(uploaded(key)).isTrue();
    assertThat(chatObjects()).isEqualTo(before);
    assertThat(log.getAll()).doesNotContain(key);
  }

  @Test
  void aRetriedRequestKeepsItsRequesterUntilItSucceedsOrIsGivenUp() {
    String key = upload(photo("jpg", 600, 400, 1), "image/jpeg");
    doThrow(SdkClientException.create("storage down")).when(objects).readUpload(key);
    requestFrom("messaging-service", UUID.randomUUID(), key);
    assertThat(rabbit.receive(MESSAGING_RESULTS, 2000)).isNull();
    doCallRealMethod().when(objects).readUpload(key);
    assertThat(messagingResult()).contains("media.attachment.ready");

    String lost = upload(photo("jpg", 600, 400, 1), "image/jpeg");
    doThrow(SdkClientException.create("storage down")).when(objects).readUpload(lost);
    requestFrom("messaging-service", UUID.randomUUID(), lost);
    assertThat(messagingResult()).contains("PROCESSING_FAILED");
    assertThat(rabbit.receive(RESULTS, 1000)).isNull();
    assertThat(rabbit.receive("media.q.dlq", 5000)).isNotNull();
  }

  /** Dừng giữa chừng: yêu cầu trả về hàng và được làm lại sau khi chạy lại. */
  @Test
  void aRequestStoppedMidwayKeepsItsRequesterAfterARestart() {
    String key = upload(photo("jpg", 600, 400, 1), "image/jpeg");
    var stopped = new java.util.concurrent.CountDownLatch(1);
    doAnswer(
            call -> {
              doCallRealMethod().when(objects).readUpload(key);
              stopped.countDown();
              throw new ProcessingStoppedException("dừng");
            })
        .when(objects)
        .readUpload(key);
    requestFrom("messaging-service", UUID.randomUUID(), key);
    await(() -> stopped.getCount() == 0);

    listeners.stop();
    listeners.start();

    assertThat(messagingResult()).contains("media.attachment.ready");
    assertThat(rabbit.receive(RESULTS, 1000)).isNull();
  }

  private void requestFrom(String source, UUID attachment, String key) {
    send(
        source == null ? "voyager.community" : "voyager.messaging",
        "media.attachment.image.requested",
        source,
        UUID.randomUUID(),
        "{\"attachmentId\":\"%s\",\"ownerId\":\"%s\",\"objectKey\":\"%s\"}"
            .formatted(attachment, UUID.randomUUID(), key));
  }

  private void send(String exchange, String type, String source, UUID event, String payload) {
    String envelope =
        "{\"eventId\":\"%s\",\"type\":\"%s\",\"version\":1,".formatted(event, type)
            + "\"occurredAt\":\"2026-12-26T00:00:00Z\","
            + (source == null ? "" : "\"source\":\"" + source + "\",")
            + "\"payload\":"
            + payload
            + "}";
    rabbit.send(exchange, type, new Message(envelope.getBytes(StandardCharsets.UTF_8)));
  }

  private String messagingResult() {
    Message message = rabbit.receive(MESSAGING_RESULTS, 20_000);
    assertThat(message).as("kết quả cho messaging-service").isNotNull();
    return new String(message.getBody(), StandardCharsets.UTF_8);
  }

  private int results(UUID attachment) {
    return jdbc.queryForObject(
        "select count(*) from outbox_events where payload like ?",
        Integer.class,
        "%" + attachment + "%");
  }

  private String upload(byte[] content, String type) {
    String key = "a/" + UUID.randomUUID();
    storage.putObject(
        b -> b.bucket("voyager-uploads").key(key).contentType(type),
        RequestBody.fromBytes(content));
    return key;
  }

  private boolean uploaded(String key) {
    return exists("voyager-uploads", key);
  }

  private boolean exists(String bucket, String key) {
    return storage.listObjectsV2(b -> b.bucket(bucket).prefix(key)).contents().stream()
        .anyMatch(o -> o.key().equals(key));
  }

  private int filesOf(UUID asset) {
    return storage
        .listObjectsV2(b -> b.bucket("voyager-chat").prefix(asset + "/"))
        .contents()
        .size();
  }

  private int chatObjects() {
    return storage.listObjectsV2(b -> b.bucket("voyager-chat")).contents().size();
  }

  private void request(UUID event, UUID attachment, String key) {
    publish(
        "media.attachment.image.requested",
        event,
        "{\"attachmentId\":\"%s\",\"ownerId\":\"%s\",\"objectKey\":\"%s\"}"
            .formatted(attachment, UUID.randomUUID(), key));
  }

  private void delete(UUID event, UUID asset) {
    publish("media.delete.requested", event, "{\"assetId\":\"" + asset + "\"}");
  }

  private void publish(String type, UUID event, String payload) {
    String envelope =
        "{\"eventId\":\"%s\",\"type\":\"%s\",\"version\":1,".formatted(event, type)
            + "\"occurredAt\":\"2026-12-25T00:00:00Z\",\"payload\":"
            + payload
            + "}";
    rabbit.send("voyager.community", type, new Message(envelope.getBytes(StandardCharsets.UTF_8)));
  }

  private String result() {
    Message message = rabbit.receive(RESULTS, 20_000);
    assertThat(message).as("kết quả từ worker").isNotNull();
    return new String(message.getBody(), StandardCharsets.UTF_8);
  }

  private int status(String url) {
    try {
      return HttpClient.newHttpClient()
          .send(
              HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.discarding())
          .statusCode();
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
