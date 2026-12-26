package vt.voyager.media_worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static vt.voyager.media_worker.TestVideos.*;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import vt.voyager.media_worker.domain.port.ObjectStoragePort;
import vt.voyager.media_worker.domain.value.Requester;

/** TC-022, TC-023; FFmpeg, RustFS, RabbitMQ và PostgreSQL thật. */
@SpringBootTest(
    properties = {
      "eureka.client.enabled=false",
      "voyager.outbox.poll-interval=200ms",
      "voyager.media.retry.delay=500ms",
      "voyager.media.retry.limit=5s",
      "voyager.media.video.time-limit=15s",
      "voyager.media.video.work-dir=target/video-work"
    })
class VideoIntegrationTest {
  private static final String RESULTS = "community.media-result.q";
  private static final Path WORK = Path.of("target", "video-work");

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

  /**
   * Thay cho ffmpeg: file nguồn có chữ HANGME thì không chịu dừng, DISKFULL thì thoát như đĩa đầy;
   * còn lại là ffmpeg thật.
   */
  private static Path fakeFfmpeg() {
    try {
      Path script = TestVideos.file("sh");
      Files.writeString(
          script,
          """
          #!/bin/sh
          input=
          previous=
          for a in "$@"; do
            if [ "$previous" = -i ]; then input=$a; fi
            previous=$a
          done
          if [ -n "$input" ] && grep -q HANGME "$input"; then trap '' TERM INT; sleep 600.731; fi
          if [ -n "$input" ] && grep -q DISKFULL "$input"; then exit 228; fi
          exec ffmpeg "$@"
          """);
      Files.setPosixFilePermissions(script, PosixFilePermissions.fromString("rwx------"));
      return script;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    String script = fakeFfmpeg().toString();
    registry.add("voyager.media.video.ffmpeg", () -> script);
    registry.add("voyager.storage.endpoint", VideoIntegrationTest::endpoint);
    registry.add("voyager.storage.public-url", VideoIntegrationTest::endpoint);
    registry.add("voyager.storage.access-key", () -> "testaccess");
    registry.add("voyager.storage.secret-key", () -> "testsecret123");
  }

  private static String endpoint() {
    return "http://localhost:" + STORAGE.getMappedPort(9000);
  }

  @Autowired S3Client storage;
  @Autowired RabbitTemplate rabbit;
  @Autowired JdbcTemplate jdbc;
  @MockitoSpyBean ObjectStoragePort objects;

  @BeforeEach
  void drain() {
    int[] quiet = {0};
    await(() -> (quiet[0] = idle() ? quiet[0] + 1 : 0) == 2);
    while (rabbit.receive(RESULTS) != null) {
      // bỏ kết quả của test trước
    }
    while (rabbit.receive("media.video.q.dlq") != null) {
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
              .filter(line -> line.matches("media(\\.video)?\\.q(\\.retry)?\\t.*"))
              .allMatch(line -> line.endsWith("\t0"))
          && jdbc.queryForObject(
                  "select count(*) from outbox_events where published_at is null", Integer.class)
              == 0;
    } catch (IOException | InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  /** 1080p ngang có tiếng, mang đủ thẻ vị trí, hãng, đời máy, giờ quay ở file và track. */
  @Test
  void turnsAVideoIntoAPlayableMp4WithAPosterAndNoMetadata() {
    Path plain = clip("1920x1080", 30, "3", "mp4");
    String[] tags = {
      "location=+10.7700+106.6900/", "make=SecretMake", "model=SecretModel",
      "creation_time=2020-02-02T02:02:02Z"
    };
    var arguments = new ArrayList<>(List.of("-i", plain.toString(), "-c", "copy"));
    for (String tag : tags) {
      for (String level : new String[] {"-metadata", "-metadata:s:v:0", "-metadata:s:a:0"}) {
        arguments.addAll(List.of(level, tag));
      }
    }
    arguments.addAll(List.of("-movflags", "use_metadata_tags"));
    Path source = ffmpeg("mp4", arguments.toArray(String[]::new));
    String key = upload(source);
    UUID attachment = UUID.randomUUID();

    request(UUID.randomUUID(), attachment, key);
    String result = result();

    assertThat(result)
        .contains("\"type\":\"media.attachment.ready\"", attachment.toString())
        .contains("\"width\":1280", "\"height\":720");
    assertThat(number(result, "durationMs")).isBetween(2900, 3100);
    UUID asset = UUID.fromString(field(result, "assetId"));
    await(() -> !exists("voyager-uploads", key));
    Path video = download(asset + "/720.mp4", "video/mp4");
    Path poster = download(asset + "/poster.jpg", "image/jpeg");
    assertThat(probe(video, "stream=codec_name")).contains("h264", "aac");
    String bytes = new String(TestVideos.bytes(video), StandardCharsets.ISO_8859_1);
    assertThat(bytes.indexOf("moov")).isPositive().isLessThan(bytes.indexOf("mdat"));
    for (String all : new String[] {bytes, probe(video, "format_tags:stream_tags")}) {
      assertThat(all)
          .doesNotContain("+10.77", "SecretMake", "SecretModel", "2020-02-02", "creation_time");
    }
    assertThat(probe(poster, "stream=width,height")).contains("width=1280", "height=720");
    assertThat(
            jdbc.queryForMap("select * from media_assets where asset_id = ?", asset))
        .containsEntry("kind", "VIDEO")
        .containsEntry("attachment_id", attachment);
    assertThat(leftovers()).isEmpty();
  }

  @ParameterizedTest
  @CsvSource({
    "portraitByRotationFlag, 720, 1280",
    "small, 640, 360",
    "sixtyFrames, 640, 360",
    "noSound, 640, 360",
    "hevcTenBit, 1280, 720",
    "mov, 640, 360",
    "webm, 640, 360",
    "webmFromABrowser, 640, 360",
    "oddSize, 360, 640",
    "coverFirst, 640, 360"
  })
  void acceptsTheUsualKinds(String kind, int width, int height) {
    Path source =
        switch (kind) {
          case "portraitByRotationFlag" ->
              ffmpeg(
                  "mp4", "-display_rotation", "90", "-i",
                  clip("1920x1080", 30, "1", "mp4").toString(), "-c", "copy");
          case "sixtyFrames" -> clip("640x360", 60, "2", "mp4");
          case "noSound" ->
              ffmpeg(
                  "mp4", "-i", clip("640x360", 30, "2", "mp4").toString(), "-an", "-c", "copy");
          case "hevcTenBit" ->
              clip(
                  "1280x720", 30, "1", "mp4", "-c:v", "libx265", "-x265-params",
                  "log-level=error", "-pix_fmt", "yuv420p10le", "-c:a", "aac");
          case "mov" -> clip("640x360", 30, "2", "mov");
          case "webm" -> webm();
          case "webmFromABrowser" -> {
            Path out = file("webm");
            TestVideos.run(
                List.of(
                    "sh", "-c",
                    "ffmpeg -v error -i '" + webm() + "' -c copy -f webm -live 1 - > '"
                        + out + "'"));
            assertThat(probe(out, "format=duration")).contains("N/A");
            yield out;
          }
          case "oddSize" ->
              clip(
                  "361x641", 30, "1", "mp4", "-c:v", "libx264", "-preset", "ultrafast",
                  "-pix_fmt", "yuv444p", "-c:a", "aac");
          case "coverFirst" -> {
            Path cover =
                ffmpeg("png", "-f", "lavfi", "-i", "color=red:size=64x64", "-frames:v", "1");
            yield ffmpeg(
                "mp4", "-i", cover.toString(), "-i",
                clip("640x360", 30, "2", "mp4").toString(), "-map", "0:v", "-map", "1:v", "-map",
                "1:a", "-c", "copy", "-disposition:v:0", "attached_pic");
          }
          default -> clip("640x360", 30, "2", "mp4");
        };

    String result = process(source);

    assertThat(result)
        .contains("media.attachment.ready", "\"width\":" + width, "\"height\":" + height);
    Path video = download(field(result, "assetId") + "/720.mp4", "video/mp4");
    assertThat(probe(video, "stream=codec_name")).startsWith("codec_name=h264");
    assertThat(probe(video, "stream=codec_name").contains("aac"))
        .isEqualTo(!kind.equals("noSound"));
    assertThat(probe(video, "stream_side_data=rotation")).isBlank();
    if (kind.equals("sixtyFrames")) {
      assertThat(probe(video, "stream=r_frame_rate")).contains("r_frame_rate=30/1");
    }
  }

  /** Cùng một cảnh: bản HDR sau khi đổi về BT.709 phải gần bản thường. */
  @ParameterizedTest
  @ValueSource(strings = {"arib-std-b67", "smpte2084"})
  void bringsHdrBackToOrdinaryColours(String transfer) {
    // Vạch màu thường: cạnh mảnh đậm màu của testsrc2 mất màu vì 4:2:0, không nói gì về phép đổi.
    Path ordinary =
        ffmpeg(
            "mp4", "-f", "lavfi", "-i", "smptehdbars=size=640x360:rate=30", "-t", "1",
            "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p");
    Path hdr =
        ffmpeg(
            "mp4", "-i", ordinary.toString(), "-vf",
            "setparams=range=tv:color_primaries=bt709:color_trc=bt709:colorspace=bt709,"
                + "zscale=p=2020:t=" + transfer + ":m=2020_ncl:r=limited:npl=203,"
                + "format=yuv420p10le",
            "-c:v", "libx265", "-x265-params", "log-level=error", "-c:a", "copy");

    String result = process(hdr);

    Path video = download(field(result, "assetId") + "/720.mp4", "video/mp4");
    assertThat(probe(video, "stream=color_transfer,color_primaries"))
        .contains("color_transfer=bt709", "color_primaries=bt709");
    String log =
        TestVideos.run(
            List.of(
                "ffmpeg", "-v", "info", "-i", video.toString(), "-i", ordinary.toString(),
                "-lavfi", "[0:v][1:v]psnr", "-f", "null", "-"));
    var psnr = Pattern.compile("average:([0-9.]+)").matcher(log);
    assertThat(psnr.find()).as(log).isTrue();
    System.out.println("PSNR " + transfer + ": " + psnr.group(1) + " dB");
    assertThat(Double.parseDouble(psnr.group(1))).isGreaterThan(25);
  }

  @ParameterizedTest
  @CsvSource({
    "180.9, mp4, media.attachment.ready",
    "181, mp4, TOO_LONG",
    "200, webm, TOO_LONG"
  })
  void limitsTheDuration(String seconds, String container, String expected) {
    Path source =
        container.equals("mp4")
            ? ffmpeg(
                "mp4", "-f", "lavfi", "-i", "color=blue:size=160x120:rate=10", "-t", seconds,
                "-c:v", "libx264", "-preset", "ultrafast")
            : noDurationWebm(seconds);

    assertThat(process(source)).contains(expected);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"rubbish", "playlist", "noMoov", "cutAfterMoov", "soundOnly", "songWithCover"})
  void refusesABadFileQuickly(String kind) throws IOException {
    Path source =
        switch (kind) {
          case "rubbish" -> Files.write(file("mp4"), new byte[50_000]);
          case "playlist" ->
              Files.writeString(
                  file("mp4"), "#EXTM3U\n#EXTINF:1,\nfile:///etc/hostname\n#EXT-X-ENDLIST\n");
          case "noMoov" -> half(clip("640x360", 30, "4", "mp4"));
          case "cutAfterMoov" ->
              half(
                  ffmpeg(
                      "mp4", "-i", clip("640x360", 30, "4", "mp4").toString(), "-c", "copy",
                      "-movflags", "+faststart"));
          case "soundOnly" ->
              ffmpeg("mp4", "-f", "lavfi", "-i", "sine", "-t", "2", "-c:a", "aac");
          default ->
              ffmpeg(
                  "mp4", "-f", "lavfi", "-i", "sine", "-f", "lavfi", "-i",
                  "color=red:size=64x64:rate=1", "-t", "2", "-map", "0:a", "-map", "1:v",
                  "-frames:v", "1", "-c:v", "png", "-c:a", "aac", "-disposition:v:0",
                  "attached_pic");
        };
    String key = upload(source);
    int before = chatObjects();
    long start = System.nanoTime();

    request(UUID.randomUUID(), UUID.randomUUID(), key);
    String result = result();

    assertThat(result).contains("media.attachment.failed", "\"code\":\"INVALID_FILE\"");
    assertThat((System.nanoTime() - start) / 1_000_000).isLessThan(5_000);
    await(() -> !exists("voyager-uploads", key));
    assertThat(chatObjects()).isEqualTo(before);
    assertThat(leftovers()).isEmpty();
  }

  /** Tiến trình lờ tín hiệu dừng: bị giết đúng hạn, không thử lại, video sau vẫn chạy. */
  @Test
  void stopsAProcessThatWillNotEndAndGoesOnWithTheNextOnes() {
    String hanging = upload(hanging());
    String second = upload(clip("320x180", 30, "1", "mp4"));
    String third = upload(clip("320x180", 30, "1", "mp4"));
    UUID[] attachments = {UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()};
    long start = System.nanoTime();

    request(UUID.randomUUID(), attachments[0], hanging);
    request(UUID.randomUUID(), attachments[1], second);
    request(UUID.randomUUID(), attachments[2], third);

    assertThat(result(40_000))
        .contains(attachments[0].toString(), "\"code\":\"PROCESSING_FAILED\"");
    assertThat((System.nanoTime() - start) / 1_000_000).isBetween(14_000L, 25_000L);
    assertThat(result()).contains(attachments[1].toString(), "media.attachment.ready");
    assertThat(result()).contains(attachments[2].toString(), "media.attachment.ready");
    assertThat(leftovers()).isEmpty();
    await(
        () ->
            ProcessHandle.allProcesses()
                .noneMatch(p -> p.info().commandLine().orElse("").contains("sleep 600.731")));
    verify(objects).download(eq(hanging), any(), any());
    assertThat(rabbit.receive("media.video.q.dlq")).isNull();
  }

  /** NFR-006: ảnh, ảnh đại diện và lệnh xoá không chờ video. */
  @Test
  void doesPicturesAndAvatarsWhileAVideoIsRunning() {
    String video = upload(hanging());
    UUID attachment = UUID.randomUUID();
    request(UUID.randomUUID(), attachment, video);
    byte[] picture = TestPictures.photo("jpg", 600, 400, 1);
    String image = put(picture);
    String avatar = put(picture);
    UUID user = UUID.randomUUID();

    publish(
        "voyager.community",
        "media.attachment.image.requested",
        UUID.randomUUID(),
        "{\"attachmentId\":\"%s\",\"ownerId\":\"%s\",\"objectKey\":\"%s\"}"
            .formatted(UUID.randomUUID(), UUID.randomUUID(), image));
    publish(
        "voyager.user",
        "media.upload.requested",
        UUID.randomUUID(),
        "{\"userId\":\"%s\",\"requestSeq\":1,\"objectKey\":\"%s\"}".formatted(user, avatar));

    assertThat(result()).contains("media.attachment.ready").doesNotContain(attachment.toString());
    Message avatarDone = rabbit.receive("user.media-result.q", 5_000);
    assertThat(avatarDone).isNotNull();
    assertThat(result(40_000)).contains(attachment.toString(), "PROCESSING_FAILED");
  }

  @Test
  void givesOneResultForARepeatedEvent() {
    String key = upload(clip("320x180", 30, "1", "mp4"));
    UUID event = UUID.randomUUID();
    UUID attachment = UUID.randomUUID();
    int before = chatObjects();

    request(event, attachment, key);
    result();
    request(event, attachment, key);

    assertThat(rabbit.receive(RESULTS, 3_000)).isNull();
    assertThat(chatObjects()).isEqualTo(before + 2);
  }

  /** RustFS lỗi và đĩa đầy là lỗi của máy: thử lại có giới hạn rồi mới báo, file gốc còn. */
  @ParameterizedTest
  @ValueSource(strings = {"storage", "disk"})
  void retriesTroubleOfTheMachineBeforeGivingUp(String trouble) throws IOException {
    Path source = clip("320x180", 30, "1", "mp4");
    if (trouble.equals("disk")) {
      Files.writeString(source, "DISKFULL", java.nio.file.StandardOpenOption.APPEND);
    }
    String key = upload(source);
    if (trouble.equals("storage")) {
      doThrow(SdkClientException.create("storage down"))
          .when(objects)
          .download(org.mockito.ArgumentMatchers.eq(key), any(), any());
    }
    long start = System.nanoTime();

    request(UUID.randomUUID(), UUID.randomUUID(), key);

    assertThat(result()).contains("\"code\":\"PROCESSING_FAILED\"");
    assertThat((System.nanoTime() - start) / 1_000_000).isGreaterThan(5_000);
    assertThat(rabbit.receive("media.video.q.dlq", 5_000)).isNotNull();
    assertThat(exists("voyager-uploads", key)).isTrue();
    assertThat(leftovers()).isEmpty();
  }

  @Test
  void deletesTheVideoAndItsPoster() {
    String result = process(clip("320x180", 30, "1", "mp4"));
    UUID asset = UUID.fromString(field(result, "assetId"));
    assertThat(exists("voyager-chat", asset + "/720.mp4")).isTrue();

    publish(
        "voyager.community",
        "media.delete.requested",
        UUID.randomUUID(),
        "{\"assetId\":\"" + asset + "\"}");

    await(() -> !exists("voyager-chat", asset + "/720.mp4"));
    await(() -> !exists("voyager-chat", asset + "/poster.jpg"));
  }

  @Autowired vt.voyager.media_worker.adapter.inbound.facade.MediaFacade facade;

  /** Hai lần giao cùng lúc: một asset, một kết quả, một bộ file. */
  @Test
  void givesOneAssetForTwoDeliveriesOfAVideoAtOnce() throws Exception {
    Path source = clip("64x48", 10, "0.3", "mp4");
    try (var pool = Executors.newFixedThreadPool(2)) {
      for (int round = 0; round < 50; round++) {
        String key = upload(source);
        UUID event = UUID.randomUUID();
        UUID attachment = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        int before = chatObjects();
        var together = new CyclicBarrier(2);
        Callable<Void> delivery =
            () -> {
              together.await();
              facade.processVideo(event, attachment, owner, key, Requester.COMMUNITY_SERVICE);
              return null;
            };
        for (var done : pool.invokeAll(List.of(delivery, delivery))) {
          done.get();
        }
        assertThat(
                jdbc.queryForObject(
                    "select count(*) from outbox_events where payload like ?",
                    Integer.class,
                    "%" + attachment + "%"))
            .isOne();
        assertThat(chatObjects()).isEqualTo(before + 2);
      }
    }
    assertThat(leftovers()).isEmpty();
  }

  private static Path webm() {
    return clip("640x360", 30, "2", "webm", "-c:v", "libvpx", "-c:a", "libopus");
  }

  private static Path noDurationWebm(String seconds) {
    Path out = file("webm");
    TestVideos.run(
        List.of(
            "sh", "-c",
            "ffmpeg -v error -f lavfi -i color=blue:size=160x120:rate=10 -t " + seconds
                + " -c:v libvpx -f webm - > '" + out + "'"));
    return out;
  }

  private static Path hanging() {
    Path source = clip("320x180", 30, "1", "mp4");
    try {
      Files.writeString(source, "HANGME", java.nio.file.StandardOpenOption.APPEND);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return source;
  }

  private static Path half(Path whole) throws IOException {
    byte[] all = TestVideos.bytes(whole);
    return Files.write(file("mp4"), java.util.Arrays.copyOf(all, all.length / 2));
  }

  private List<Path> leftovers() {
    try (var files = Files.list(WORK)) {
      return files.toList();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private String process(Path source) {
    request(UUID.randomUUID(), UUID.randomUUID(), upload(source));
    return result(40_000);
  }

  private String upload(Path file) {
    return put(TestVideos.bytes(file));
  }

  private String put(byte[] content) {
    String key = "a/" + UUID.randomUUID();
    storage.putObject(b -> b.bucket("voyager-uploads").key(key), RequestBody.fromBytes(content));
    return key;
  }

  /** Tải về, kiểm kiểu, header cache và việc đọc không chữ ký bị từ chối. */
  private Path download(String key, String type) {
    var object = storage.getObjectAsBytes(b -> b.bucket("voyager-chat").key(key));
    assertThat(object.response().contentType()).isEqualTo(type);
    assertThat(object.response().cacheControl()).isEqualTo("private, max-age=600, immutable");
    try {
      var unsigned =
          HttpClient.newHttpClient()
              .send(
                  HttpRequest.newBuilder(URI.create(endpoint() + "/voyager-chat/" + key)).build(),
                  HttpResponse.BodyHandlers.discarding());
      assertThat(unsigned.statusCode()).isEqualTo(403);
      return Files.write(file(key.substring(key.lastIndexOf('.') + 1)), object.asByteArray());
    } catch (IOException | InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  private boolean exists(String bucket, String key) {
    return storage.listObjectsV2(b -> b.bucket(bucket).prefix(key)).contents().stream()
        .anyMatch(o -> o.key().equals(key));
  }

  private int chatObjects() {
    return storage.listObjectsV2(b -> b.bucket("voyager-chat")).contents().size();
  }

  /** TC-004: hàng video cũng nhận yêu cầu của messaging-service và trả đúng nơi. */
  @Test
  void answersMessagingServiceOnItsOwnQueue() {
    UUID attachment = UUID.randomUUID();
    String envelope =
        "{\"eventId\":\"%s\",\"type\":\"media.attachment.video.requested\",\"version\":1,"
                .formatted(UUID.randomUUID())
            + "\"occurredAt\":\"2026-12-26T00:00:00Z\",\"source\":\"messaging-service\","
            + "\"payload\":{\"attachmentId\":\"%s\",\"ownerId\":\"%s\",\"objectKey\":\"%s\"}}"
                .formatted(attachment, UUID.randomUUID(), upload(clip("320x180", 30, "1", "mp4")));

    rabbit.send(
        "voyager.messaging",
        "media.attachment.video.requested",
        new Message(envelope.getBytes(StandardCharsets.UTF_8)));

    Message result = rabbit.receive("messaging.media-result.q", 30_000);
    assertThat(result).isNotNull();
    assertThat(new String(result.getBody(), StandardCharsets.UTF_8))
        .contains("media.attachment.ready", attachment.toString());
    assertThat(rabbit.receive(RESULTS, 1000)).isNull();
  }

  private void request(UUID event, UUID attachment, String key) {
    publish(
        "voyager.community",
        "media.attachment.video.requested",
        event,
        "{\"attachmentId\":\"%s\",\"ownerId\":\"%s\",\"objectKey\":\"%s\"}"
            .formatted(attachment, UUID.randomUUID(), key));
  }

  private void publish(String exchange, String type, UUID event, String payload) {
    String envelope =
        "{\"eventId\":\"%s\",\"type\":\"%s\",\"version\":1,".formatted(event, type)
            + "\"occurredAt\":\"2026-12-25T00:00:00Z\",\"payload\":"
            + payload
            + "}";
    rabbit.send(exchange, type, new Message(envelope.getBytes(StandardCharsets.UTF_8)));
  }

  private String result() {
    return result(20_000);
  }

  private String result(int millis) {
    Message message = rabbit.receive(RESULTS, millis);
    assertThat(message).as("kết quả từ worker").isNotNull();
    return new String(message.getBody(), StandardCharsets.UTF_8);
  }

  private static void await(java.util.function.BooleanSupplier condition) {
    long deadline = System.nanoTime() + 30_000_000_000L;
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

  private static int number(String json, String name) {
    var matcher = Pattern.compile("\"" + name + "\":(\\d+)").matcher(json);
    assertThat(matcher.find()).as("%s trong %s", name, json).isTrue();
    return Integer.parseInt(matcher.group(1));
  }
}
