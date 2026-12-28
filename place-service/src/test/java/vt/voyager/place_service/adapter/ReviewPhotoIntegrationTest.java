package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static vt.voyager.place_service.domain.value.CriteriaSet.HOTEL;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import software.amazon.awssdk.services.s3.S3Client;
import tools.jackson.databind.JsonNode;
import vt.voyager.place_service.adapter.inbound.facade.ReviewPhotoFacade;
import vt.voyager.place_service.domain.value.PhotoError;
import vt.voyager.place_service.domain.value.PlaceCategory;

/** TC-012: ảnh trong đánh giá, với RustFS và RabbitMQ thật; media-worker do test đóng vai. */
@TestPropertySource(
    properties = {
      "voyager.outbox.poll-interval=300ms",
      "spring.rabbitmq.listener.simple.auto-startup=true",
      "voyager.events.retry.delay=300ms"
    })
class ReviewPhotoIntegrationTest extends ReviewTestSupport {
  private static final long TEN_MB = 10L * 1024 * 1024;

  @ServiceConnection
  static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4.1-management-alpine");

  @SuppressWarnings("resource")
  static final GenericContainer<?> STORAGE =
      new GenericContainer<>("rustfs/rustfs:1.0.1")
          .withEnv("RUSTFS_ACCESS_KEY", "testaccess")
          .withEnv("RUSTFS_SECRET_KEY", "testsecret123")
          .withExposedPorts(9000)
          .waitingFor(Wait.forHttp("/health").forPort(9000));

  static {
    RABBIT.start();
    STORAGE.start();
  }

  @DynamicPropertySource
  static void storage(DynamicPropertyRegistry registry) {
    String endpoint = "http://" + STORAGE.getHost() + ":" + STORAGE.getMappedPort(9000);
    registry.add("voyager.storage.endpoint", () -> endpoint);
    registry.add("voyager.storage.access-key", () -> "testaccess");
    registry.add("voyager.storage.secret-key", () -> "testsecret123");
  }

  @Autowired S3Client s3;
  @Autowired RabbitTemplate rabbit;
  @Autowired ReviewPhotoFacade photos;
  @Autowired DataSource dataSource;

  @Value("${voyager.media-link.secret}")
  String linkSecret;

  private final HttpClient browser = HttpClient.newHttpClient();

  @BeforeAll
  static void bucket(@Autowired S3Client s3) {
    s3.createBucket(b -> b.bucket("voyager-uploads"));
  }

  @BeforeEach
  void emptyWorkQueue() {
    // Lượt phát đầu tiên mới khai hàng; khai sẵn để dọn được trước khi test.
    new RabbitAdmin(rabbit).initialize();
    new RabbitAdmin(rabbit).purgeQueue("media.q", false);
  }

  @Test
  void xinLinkRoiTaiLenDuocVaLinkSongMuoiPhut() throws Exception {
    var me = member();
    var response =
        requestUploads(me, file("image/jpeg", 3), file("image/png", 4), file("image/webp", TEN_MB));

    assertThat(response.statusCode()).isEqualTo(201);
    var items = body(response).path("items");
    assertThat(items.size()).isEqualTo(3);
    for (var item : items) {
      assertThat(item.path("uploadUrl").asString()).contains("X-Amz-Expires=600");
      assertThat(Instant.parse(item.path("expiresAt").asString()))
          .isBetween(CLOCK.instant().plusSeconds(590), CLOCK.instant().plusSeconds(601));
    }
    assertThat(upload(items.get(0), "image/jpeg", 3)).isEqualTo(200);
    // Link chỉ nhận đúng loại đã khai.
    assertThat(upload(items.get(1), "text/html", 4)).isEqualTo(403);
    assertThat(
            count(
                "select count(*) from review_photos where owner_id = ? and status = 'UPLOADING'",
                me.id()))
        .isEqualTo(3);
  }

  @Test
  void khaiSaiBiTuChoi() {
    var me = member();
    var five = List.of(file("image/jpeg", 1), file("image/jpeg", 1), file("image/jpeg", 1),
        file("image/jpeg", 1), file("image/jpeg", 1));
    assertThat(requestUploads(me, five.toArray(Map[]::new)).statusCode()).isEqualTo(201);
    var six = new ArrayList<>(five);
    six.add(file("image/jpeg", 1));
    for (var files :
        List.of(
            six,
            List.<Map<String, Object>>of(),
            List.of(file("image/gif", 1)),
            List.of(file("video/mp4", 1)),
            List.of(file("image/jpeg", 0)),
            List.of(file("image/jpeg", TEN_MB + 1)))) {
      var response = requestUploads(me, files.toArray(Map[]::new));
      assertThat(outcome(response)).as("%s", files).isEqualTo("400 VALIDATION_FAILED");
      assertThat(body(response).path("field").asString()).isEqualTo("files");
    }
    assertThat(outcome(send("POST", "/api/reviews/photos", me.token(), "{}")))
        .isEqualTo("400 VALIDATION_FAILED");
  }

  @Test
  void taiKhoanBiKhoaKhongXinDuocLink() {
    var me = member();
    jdbc.update("insert into contributors (contributor_id, locked) values (?, true)", me.id());

    assertThat(outcome(requestUploads(me, file("image/jpeg", 3)))).isEqualTo("403 FORBIDDEN");
  }

  @Test
  void dangKemAnhThiHienNgayVaGuiYeuCauXuLyTheoDungThuTu() {
    var me = member();
    var first = uploaded(me);
    var second = uploaded(me);
    var draft = withPhotos(draft(place(PlaceCategory.HOTEL), HOTEL, 5), second, first);

    var created = post(me, draft);

    assertThat(created.statusCode()).isEqualTo(201);
    var shown = body(created).path("photos");
    assertThat(ids(shown)).containsExactly(second, first);
    assertThat(shown.get(0).path("status").asString()).isEqualTo("PROCESSING");
    assertThat(shown.get(0).path("url480").isNull()).isTrue();
    var requests = List.of(message(), message());
    for (var request : requests) {
      assertThat(request.path("type").asString()).isEqualTo("media.attachment.image.requested");
      assertThat(request.path("source").asString()).isEqualTo("place-service");
      var payload = request.path("payload");
      assertThat(payload.path("ownerId").asString()).isEqualTo(me.id().toString());
      assertThat(payload.path("objectKey").asString())
          .isEqualTo("review/" + payload.path("attachmentId").asString());
    }
    assertThat(requests.stream().map(r -> r.path("payload").path("attachmentId").asString()))
        .containsExactlyInAnyOrder(first, second);

    // Gửi lại cùng mã khi ảnh đã thuộc chính đánh giá này, file gốc đã bị media-worker dọn.
    s3.deleteObject(b -> b.bucket("voyager-uploads").key("review/" + first));
    var again = post(me, draft);
    assertThat(again.statusCode()).isEqualTo(200);
    assertThat(ids(body(again).path("photos"))).containsExactly(second, first);
    assertNoMessage();
  }

  @Test
  void anhKhongDungDuocThi409VaKhongGhiGi() {
    var me = member();
    var place = place(PlaceCategory.HOTEL);
    var notUploaded = body(requestUploads(me, file("image/jpeg", 3))).path("items").get(0)
        .path("photoId").asString();
    var ofOther = uploaded(member());
    var used = uploaded(me);
    post(me, withPhotos(draft(place(PlaceCategory.HOTEL), HOTEL, 5), used));
    message();
    var old = uploaded(me);
    CLOCK.advance(Duration.ofMinutes(61));

    for (String id : List.of(notUploaded, ofOther, used, old, UUID.randomUUID().toString(), "x")) {
      var response = post(me, withPhotos(draft(place, HOTEL, 5), id));
      assertThat(outcome(response)).as(id).isEqualTo("409 UPLOAD_MISSING");
    }
    var twice = uploaded(me);
    var duplicated = post(me, withPhotos(draft(place, HOTEL, 5), twice, twice));
    assertThat(body(duplicated).path("field").asString()).isEqualTo("photoIds");
    var six = new ArrayList<String>();
    for (int i = 0; i < 6; i++) {
      six.add(uploaded(me));
    }
    var tooMany = post(me, withPhotos(draft(place, HOTEL, 5), six.toArray(String[]::new)));
    assertThat(outcome(tooMany)).isEqualTo("400 VALIDATION_FAILED");
    assertThat(count("select count(*) from reviews where place_id = ?", place)).isZero();
    assertNoMessage();
  }

  @Test
  void ketQuaXuLyDoiTrangThaiVaLapHayTreKhongDoiGi() throws Exception {
    var me = member();
    var good = uploaded(me);
    var bad = uploaded(me);
    var place = place(PlaceCategory.HOTEL);
    post(me, withPhotos(draft(place, HOTEL, 5), good, bad));
    message();
    message();
    var asset = UUID.randomUUID();

    photos.ready(UUID.fromString(good), asset, 800, 600);
    photos.failed(UUID.fromString(bad), PhotoError.TOO_MANY_PIXELS);
    photos.ready(UUID.fromString(good), asset, 800, 600);
    photos.failed(UUID.fromString(good), PhotoError.PROCESSING_FAILED);
    assertNoMessage();

    var shown = body(mine(me, place)).path("review").path("photos");
    var ready = shown.get(0);
    assertThat(ready.path("status").asString()).isEqualTo("READY");
    assertThat(ready.path("width").asInt()).isEqualTo(800);
    assertThat(ready.path("height").asInt()).isEqualTo(600);
    assertThat(ready.path("error").isNull()).isTrue();
    for (var variant : List.of("480", "1080", "2048")) {
      assertLink(ready.path("url" + variant).asString(), asset, variant);
    }
    assertThat(shown.get(1).path("status").asString()).isEqualTo("FAILED");
    assertThat(shown.get(1).path("error").asString()).isEqualTo("TOO_MANY_PIXELS");
    assertThat(shown.get(1).path("url480").isNull()).isTrue();

    // Ảnh đã hỏng mà kết quả xong tới muộn: file vừa tạo không ai dùng được.
    var orphan = UUID.randomUUID();
    photos.ready(UUID.fromString(bad), orphan, 10, 10);
    assertDeleteRequested(orphan);
    // Kết quả hỏng của ảnh không còn dòng thì không có gì để làm.
    photos.failed(UUID.randomUUID(), PhotoError.INVALID_FILE);
    var gone = UUID.randomUUID();
    photos.ready(UUID.randomUUID(), gone, 10, 10);
    assertDeleteRequested(gone);
  }

  @Test
  void suaGiuAnhHongDoiThuTuVaXoaAnhBiBo() {
    var me = member();
    var kept = uploaded(me);
    var broken = uploaded(me);
    var dropped = uploaded(me);
    var place = place(PlaceCategory.HOTEL);
    var id = body(post(me, withPhotos(draft(place, HOTEL, 5), kept, broken, dropped)))
        .path("id").asString();
    drain(3);
    var asset = UUID.randomUUID();
    photos.ready(UUID.fromString(dropped), asset, 8, 8);
    photos.failed(UUID.fromString(broken), PhotoError.INVALID_FILE);
    var added = uploaded(me);

    var edited = put(me, id, withPhotos(edit(0, HOTEL, 4), added, broken, kept));

    assertThat(edited.statusCode()).isEqualTo(200);
    var shown = body(edited).path("photos");
    assertThat(ids(shown)).containsExactly(added, broken, kept);
    assertThat(shown.get(1).path("status").asString()).isEqualTo("FAILED");
    var messages = List.of(message(), message());
    assertThat(messages.stream().map(m -> m.path("type").asString()))
        .containsExactlyInAnyOrder("media.attachment.image.requested", "media.delete.requested");
    assertNoMessage();
    assertThat(count("select count(*) from review_photos where id = ?::uuid", dropped)).isZero();

    // Sửa với ảnh không dùng được thì không đổi gì.
    var refused = put(me, id, withPhotos(edit(1, HOTEL, 1), dropped));
    assertThat(outcome(refused)).isEqualTo("409 UPLOAD_MISSING");
    assertThat(ids(body(mine(me, place)).path("review").path("photos")))
        .containsExactly(added, broken, kept);
  }

  @Test
  void xoaDanhGiaThiXoaAnhVaKetQuaToiSauYeuCauXoaFile() {
    var me = member();
    var done = uploaded(me);
    var pending = uploaded(me);
    var id = body(post(me, withPhotos(draft(place(PlaceCategory.HOTEL), HOTEL, 5), done, pending)))
        .path("id").asString();
    drain(2);
    var asset = UUID.randomUUID();
    photos.ready(UUID.fromString(done), asset, 8, 8);

    assertThat(delete(me, id).statusCode()).isEqualTo(204);

    assertDeleteRequested(asset);
    assertNoMessage();
    assertThat(count("select count(*) from review_photos where owner_id = ?", me.id())).isZero();
    var late = UUID.randomUUID();
    photos.ready(UUID.fromString(pending), late, 8, 8);
    assertDeleteRequested(late);
  }

  @Test
  void donAnhDoDang() {
    var me = member();
    var unused = uploaded(me);
    var waiting = uploaded(me);
    var place = place(PlaceCategory.HOTEL);
    post(me, withPhotos(draft(place, HOTEL, 5), waiting));
    CLOCK.advance(Duration.ofMinutes(59));
    photos.cleanUp();
    assertThat(count("select count(*) from review_photos where id = ?::uuid", unused)).isOne();

    CLOCK.advance(Duration.ofMinutes(2));
    photos.cleanUp();
    assertThat(count("select count(*) from review_photos where id = ?::uuid", unused)).isZero();
    assertThat(status(me, place)).isEqualTo("PROCESSING");

    CLOCK.advance(Duration.ofHours(23));
    photos.cleanUp();
    var photo = body(mine(me, place)).path("review").path("photos").get(0);
    assertThat(photo.path("status").asString()).isEqualTo("FAILED");
    assertThat(photo.path("error").asString()).isEqualTo("PROCESSING_FAILED");
  }

  @Test
  void khoFileNgungThi503ConDanhGiaKhongAnhVanDang() {
    var me = member();
    var photo = uploaded(me);
    var place = place(PlaceCategory.HOTEL);
    var docker = STORAGE.getDockerClient();
    docker.pauseContainerCmd(STORAGE.getContainerId()).exec();
    try {
      assertThat(outcome(post(me, withPhotos(draft(place, HOTEL, 5), photo))))
          .isEqualTo("503 DEPENDENCY_UNAVAILABLE");
      assertThat(outcome(requestUploads(me, file("image/jpeg", 3))))
          .isEqualTo("503 DEPENDENCY_UNAVAILABLE");
      assertThat(post(me, draft(place, HOTEL, 5)).statusCode()).isEqualTo(201);
    } finally {
      docker.unpauseContainerCmd(STORAGE.getContainerId()).exec();
    }
  }

  @Test
  void haiDanhGiaCungLayMotAnhThiChiMotDuoc() {
    for (int round = 0; round < 5; round++) {
      var me = member();
      var photo = uploaded(me);
      var one = withPhotos(draft(place(PlaceCategory.HOTEL), HOTEL, 5), photo);
      var two = withPhotos(draft(place(PlaceCategory.HOTEL), HOTEL, 1), photo);

      List<Callable<String>> calls =
          List.of(() -> outcome(post(me, one)), () -> outcome(post(me, two)));

      assertThat(together(calls)).containsExactlyInAnyOrder("201", "409 UPLOAD_MISSING");
      assertThat(count("select count(*) from reviews where author_id = ?", me.id())).isOne();
    }
  }

  @Test
  void ketQuaTuMediaWorkerCapNhatAnh() {
    var me = member();
    var good = uploaded(me);
    var bad = uploaded(me);
    var strange = uploaded(me);
    var place = place(PlaceCategory.HOTEL);
    post(me, withPhotos(draft(place, HOTEL, 5), good, bad, strange));
    drain(3);
    var asset = UUID.randomUUID();

    // Message hỏng vào DLQ, không chặn message sau.
    for (String broken :
        List.of(
            "khong phai json",
            envelope("media.ready", "{}"),
            envelope("media.attachment.ready", "{\"attachmentId\":\"" + good + "\"}"))) {
      publish("media.attachment.ready.place", broken);
      assertThat(rabbit.receive("place.media-result.q.dlq", 10_000)).as(broken).isNotNull();
    }
    publish("media.attachment.ready.place", ready(good, asset));
    publish("media.attachment.failed.place", failed(bad, "INVALID_FILE"));
    publish("media.attachment.failed.place", failed(strange, "MA_MOI"));

    await(() -> statuses(me).equals(List.of("FAILED", "FAILED", "READY")));
    var shown = body(mine(me, place)).path("review").path("photos");
    assertThat(shown.get(0).path("width").asInt()).isEqualTo(800);
    assertThat(shown.get(0).path("height").asInt()).isEqualTo(600);
    assertThat(shown.get(1).path("error").asString()).isEqualTo("INVALID_FILE");
    assertThat(shown.get(2).path("error").asString()).isEqualTo("PROCESSING_FAILED");
  }

  @Test
  void dongAnhDangBiGiuThiKetQuaDuocThuLai() throws SQLException {
    var me = member();
    var photo = uploaded(me);
    post(me, withPhotos(draft(place(PlaceCategory.HOTEL), HOTEL, 5), photo));
    message();
    var waiting =
        "select count(*) from pg_stat_activity where wait_event_type = 'Lock'"
            + " and query like '%review_photos%'";

    try (Connection holder = dataSource.getConnection()) {
      holder.setAutoCommit(false);
      try (var lock =
          holder.prepareStatement("select 1 from review_photos where id = ?::uuid for update")) {
        lock.setString(1, photo);
        lock.executeQuery();
        publish("media.attachment.ready.place", ready(photo, UUID.randomUUID()));
        await(() -> count(waiting) == 1);
        // Quá lock_timeout: lần này hỏng, message sang hàng chờ.
        await(() -> count(waiting) == 0);
      } finally {
        holder.rollback();
        holder.setAutoCommit(true);
      }
    }

    await(() -> statuses(me).equals(List.of("READY")));
  }

  @Test
  void danhSachChiHienAnhXongVaAnhDangXuLyVaLocCoAnh() {
    var me = member();
    var done = uploaded(me);
    var broken = uploaded(me);
    var pending = uploaded(me);
    var place = place(PlaceCategory.HOTEL);
    var withPictures =
        body(post(me, withPhotos(draft(place, HOTEL, 5), pending, broken, done)))
            .path("id")
            .asString();
    var other = member();
    var onlyBroken = uploaded(other);
    post(other, withPhotos(draft(place, HOTEL, 4), onlyBroken));
    post(member(), draft(place, HOTEL, 3));
    drain(4);
    var asset = UUID.randomUUID();
    photos.ready(UUID.fromString(done), asset, 8, 8);
    photos.failed(UUID.fromString(broken), PhotoError.INVALID_FILE);
    photos.failed(UUID.fromString(onlyBroken), PhotoError.INVALID_FILE);

    var all = body(call("GET", "/api/places/" + place + "/reviews?sort=HIGHEST", null));
    var shown = all.path("items").get(0).path("photos");

    assertThat(ids(shown)).containsExactly(pending, done);
    assertThat(shown.get(0).path("status").asString()).isEqualTo("PROCESSING");
    assertThat(shown.get(0).path("url480").isNull()).isTrue();
    assertThat(shown.get(1).path("url1080").asString()).contains("/voyager-chat/" + asset + "/");
    assertThat(shown.get(1).path("error").isNull()).isTrue();
    assertThat(all.path("items").get(1).path("photos").isEmpty()).isTrue();

    var filtered = body(call("GET", "/api/places/" + place + "/reviews?photos=true", null));
    assertThat(ids(filtered.path("items"))).containsExactly(withPictures);
    var signedIn = body(call("GET", "/api/reviews?placeId=" + place + "&photos=true", member().token()));
    assertThat(ids(signedIn.path("items").get(0).path("photos"))).containsExactly(pending, done);
  }

  private static String envelope(String type, String payload) {
    return "{\"eventId\":\"%s\",\"type\":\"%s\",\"version\":1,\"payload\":%s}"
        .formatted(UUID.randomUUID(), type, payload);
  }

  /** Đúng tên trường của {@code MediaAttachmentReady} bên media-worker. */
  private static String ready(String photo, UUID asset) {
    return envelope(
        "media.attachment.ready",
        "{\"attachmentId\":\"%s\",\"assetId\":\"%s\",\"width\":800,\"height\":600,\"durationMs\":null}"
            .formatted(photo, asset));
  }

  private static String failed(String photo, String code) {
    return envelope(
        "media.attachment.failed",
        "{\"attachmentId\":\"%s\",\"code\":\"%s\"}".formatted(photo, code));
  }

  private void publish(String routingKey, String body) {
    rabbit.send("voyager.media", routingKey, MessageBuilder.withBody(body.getBytes()).build());
  }

  private List<String> statuses(Member me) {
    return jdbc.queryForList(
        "select status from review_photos where owner_id = ? order by status",
        String.class,
        me.id());
  }

  private static void await(BooleanSupplier done) {
    long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
    while (!done.getAsBoolean()) {
      assertThat(System.nanoTime()).as("quá 30 giây").isLessThan(deadline);
      Thread.onSpinWait();
    }
  }

  private static Map<String, Object> file(String contentType, long size) {
    return Map.of("contentType", contentType, "size", size);
  }

  @SafeVarargs
  private HttpResponse<String> requestUploads(Member me, Map<String, Object>... files) {
    return send(
        "POST",
        "/api/reviews/photos",
        me.token(),
        json.writeValueAsString(Map.of("files", List.of(files))));
  }

  /** Xin một link rồi tải lên thật. */
  private String uploaded(Member me) {
    var item = body(requestUploads(me, file("image/jpeg", 3))).path("items").get(0);
    assertThat(upload(item, "image/jpeg", 3)).isEqualTo(200);
    return item.path("photoId").asString();
  }

  private int upload(JsonNode item, String contentType, int size) {
    var request =
        HttpRequest.newBuilder(URI.create(item.path("uploadUrl").asString()))
            .header("Content-Type", contentType)
            .PUT(HttpRequest.BodyPublishers.ofByteArray(new byte[size]))
            .build();
    try {
      return browser.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    } catch (IOException | InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  private static Map<String, Object> withPhotos(Map<String, Object> body, String... ids) {
    body.put("photoIds", List.of(ids));
    return body;
  }

  private static List<String> ids(JsonNode photos) {
    var ids = new ArrayList<String>();
    photos.forEach(photo -> ids.add(photo.path("id").asString()));
    return ids;
  }

  private String status(Member me, UUID place) {
    return body(mine(me, place)).path("review").path("photos").get(0).path("status").asString();
  }

  private JsonNode message() {
    var message = rabbit.receive("media.q", 10_000);
    assertThat(message).isNotNull();
    return json.readTree(message.getBody());
  }

  private void drain(int messages) {
    for (int i = 0; i < messages; i++) {
      message();
    }
  }

  /** Chờ outbox phát hết rồi mới kết luận là hàng trống. */
  private void assertNoMessage() {
    assertThat(count("select count(*) from outbox_events")).isZero();
    assertThat(rabbit.receive("media.q", 200)).isNull();
  }

  private void assertDeleteRequested(UUID asset) {
    var message = message();
    assertThat(message.path("type").asString()).isEqualTo("media.delete.requested");
    assertThat(message.path("source").asString()).isEqualTo("place-service");
    assertThat(message.path("payload").path("assetId").asString()).isEqualTo(asset.toString());
  }

  /** Đúng luật {@code infra/cdn/s3.js} kiểm: HMAC trên đường dẫn và giờ hết hạn. */
  private void assertLink(String link, UUID asset, String variant) throws GeneralSecurityException {
    var uri = URI.create(link);
    String path = "/voyager-chat/" + asset + "/" + variant + ".jpg";
    assertThat(uri.getPath()).isEqualTo(path);
    var query = uri.getQuery().split("&");
    long expires = Long.parseLong(query[0].substring("e=".length()));
    assertThat(expires - CLOCK.instant().getEpochSecond()).isBetween(299L, 600L);
    var mac = Mac.getInstance("HmacSHA256");
    mac.init(new SecretKeySpec(linkSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
    assertThat(query[1])
        .isEqualTo(
            "s="
                + HexFormat.of()
                    .formatHex(
                        mac.doFinal((path + "\n" + expires).getBytes(StandardCharsets.UTF_8))));
  }
}
