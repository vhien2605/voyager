package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.output.OutputFrame;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import vt.voyager.community_service.adapter.configuration.MediaLinkProperties;
import vt.voyager.community_service.adapter.inbound.facade.MediaLinks;
import vt.voyager.community_service.application.dto.AttachmentView;
import vt.voyager.community_service.domain.value.AttachmentKind;
import vt.voyager.community_service.domain.value.AttachmentStatus;

/**
 * TC-025: Nginx với đúng cấu hình {@code infra/cdn/} và RustFS thật, link do lớp của service sinh
 * ra. Link sai được chứng minh không tới RustFS bằng access log của Nginx (không có upstream).
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class SignedLinkCdnTest {
  private static final String SECRET = HttpTestSupport.LINK_SECRET;
  private static final Pattern ACCESS = Pattern.compile("^\\d{4}-.*");
  private static final String A = "11111111-1111-1111-1111-111111111111";
  private static final String B = "22222222-2222-2222-2222-222222222222";
  private static final String PICTURE = "/voyager-chat/" + A + "/2048.jpg";
  private static final String SMALL = "/voyager-chat/" + A + "/480.jpg";
  private static final String VIDEO = "/voyager-chat/" + B + "/720.mp4";
  private static final String OTHER = "/voyager-chat/" + B + "/2048.jpg";
  private static final String FRESH = "/voyager-chat/" + B + "/480.jpg";

  private static final Network NETWORK = Network.newNetwork();
  private static final GenericContainer<?> STORE =
      Rustfs.container().withNetwork(NETWORK).withNetworkAliases("rustfs");
  private static final GenericContainer<?> CDN = nginx(SECRET);
  private static final Map<String, byte[]> DATA = new LinkedHashMap<>();
  private static final HttpClient HTTP = HttpClient.newHttpClient();

  /** Cùng phiên bản với service cdn trong infra/compose.yaml. */
  private static String image() {
    try {
      var found =
          Pattern.compile("image: (nginx:\\S+)")
              .matcher(Files.readString(Path.of("../infra/compose.yaml")));
      if (found.find()) {
        return found.group(1);
      }
      throw new IllegalStateException("compose không có image nginx");
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  private static GenericContainer<?> nginx(String secret) {
    var container =
        new GenericContainer<>(image())
            .withNetwork(NETWORK)
            .withExposedPorts(80)
            .withEnv("S3_ACCESS_KEY", Rustfs.ACCESS_KEY)
            .withEnv("S3_SECRET_KEY", Rustfs.SECRET_KEY)
            .withCopyFileToContainer(
                MountableFile.forHostPath("../infra/cdn/nginx.conf"), "/etc/nginx/nginx.conf")
            .withCopyFileToContainer(
                MountableFile.forHostPath("../infra/cdn/s3.js"), "/etc/nginx/s3.js")
            .waitingFor(Wait.forListeningPort());
    return secret == null ? container : container.withEnv("MEDIA_LINK_SECRET", secret);
  }

  @BeforeAll
  static void start() {
    STORE.start();
    CDN.start();
    var random = new Random(1);
    for (var entry :
        List.of(
            Map.entry(PICTURE, 1_700_000),
            Map.entry(SMALL, 60_000),
            Map.entry(VIDEO, 5_300_000),
            Map.entry(OTHER, 50_000),
            Map.entry(FRESH, 300),
            Map.entry("/voyager-uploads/x/a.jpg", 500))) {
      var bytes = new byte[entry.getValue()];
      random.nextBytes(bytes);
      DATA.put(entry.getKey(), bytes);
    }
    try (var s3 = Rustfs.client(STORE)) {
      s3.createBucket(b -> b.bucket("voyager-chat"));
      s3.createBucket(b -> b.bucket("voyager-uploads"));
      DATA.forEach((path, bytes) -> upload(s3, path, bytes));
    }
  }

  private static void upload(S3Client s3, String path, byte[] bytes) {
    var parts = path.substring(1).split("/", 2);
    s3.putObject(
        o ->
            o.bucket(parts[0])
                .key(parts[1])
                .contentType(path.endsWith(".mp4") ? "video/mp4" : "image/jpeg")
                .cacheControl("private, max-age=600, immutable"),
        RequestBody.fromBytes(bytes));
  }

  @AfterAll
  static void stop() {
    CDN.stop();
    STORE.stop();
    NETWORK.close();
  }

  private static String base(GenericContainer<?> cdn) {
    return "http://" + cdn.getHost() + ":" + cdn.getMappedPort(80);
  }

  /** Link đúng như service sinh ra, chỉ lấy phần sau địa chỉ CDN. */
  private static String link(String path) {
    var parts = path.split("/");
    var links = new MediaLinks(new MediaLinkProperties("", SECRET), new MutableClock());
    return links.link(UUID.fromString(parts[2]), parts[3]);
  }

  private static String signed(String path, long ttl, String secret, String signedPath) {
    long e = Instant.now().getEpochSecond() + ttl;
    return path + "?e=" + e + "&s=" + Hmac.hex(secret, signedPath + "\n" + e);
  }

  private static String signed(String path) {
    return signed(path, 400, SECRET, path);
  }

  private static HttpResponse<byte[]> call(
      GenericContainer<?> cdn, String method, String target, String... headers) {
    var request =
        HttpRequest.newBuilder(URI.create(base(cdn) + target))
            .timeout(Duration.ofSeconds(20))
            .method(method, HttpRequest.BodyPublishers.noBody());
    if (headers.length > 0) {
      request.headers(headers);
    }
    try {
      return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
    } catch (IOException | InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  private static HttpResponse<byte[]> get(String target, String... headers) {
    return call(CDN, "GET", target, headers);
  }

  private static List<String> accessLog() {
    return CDN.getLogs(OutputFrame.OutputType.STDOUT)
        .lines()
        .filter(it -> ACCESS.matcher(it).matches())
        .toList();
  }

  /** Các dòng access log viết thêm sau {@code before} dòng. */
  private static List<String> newLines(int before, int expected) {
    HttpTestSupport.await(() -> accessLog().size() >= before + expected);
    var lines = accessLog();
    return lines.subList(before, lines.size());
  }

  private static Map<String, String> wrongLinks() {
    long e = Instant.now().getEpochSecond() + 400;
    var good = Hmac.hex(SECRET, PICTURE + "\n" + e);
    var flipped = (good.charAt(0) == '0' ? '1' : '0') + good.substring(1);
    var wrong = new LinkedHashMap<String, String>();
    wrong.put("không tham số", PICTURE);
    wrong.put("thiếu s", PICTURE + "?e=" + e);
    wrong.put("thiếu e", PICTURE + "?s=" + good);
    wrong.put("đổi một ký tự", PICTURE + "?e=" + e + "&s=" + flipped);
    wrong.put("tăng e", PICTURE + "?e=" + (e + 1) + "&s=" + good);
    wrong.put("hết hạn 1 giây", signed(PICTURE, -1, SECRET, PICTURE));
    wrong.put("chữ ký của file khác", signed(PICTURE, 400, SECRET, OTHER));
    wrong.put("đổi variant", SMALL + "?e=" + e + "&s=" + good);
    wrong.put("sai khoá", signed(PICTURE, 400, "x", PICTURE));
    wrong.put("khoá rỗng", signed(PICTURE, 400, "", PICTURE));
    wrong.put("chữ ký hoa", PICTURE + "?e=" + e + "&s=" + good.toUpperCase());
    wrong.put("lặp tham số", PICTURE + "?e=" + e + "&s=" + good + "&s=" + good);
    var letters = Hmac.hex(SECRET, PICTURE + "\n" + e + "x");
    wrong.put("e có chữ", PICTURE + "?e=" + e + "x&s=" + letters);
    var query = "?e=" + e + "&s=" + good;
    wrong.put(".. ra file khác", "/voyager-chat/" + A + "/../" + B + "/2048.jpg" + query);
    wrong.put("bucket uploads", signed("/voyager-uploads/x/a.jpg"));
    var upload = "/voyager-uploads/x/a.jpg";
    wrong.put(".. sang uploads", signed("/voyager-chat/.." + upload, 400, SECRET, upload));
    wrong.put("gốc", "/");
    wrong.put("liệt kê bucket", signed("/voyager-chat/"));
    wrong.put(
        "xuống dòng trong đường dẫn",
        signed(PICTURE + "%0d%0aX:%201", 400, SECRET, PICTURE + "\r\nX: 1"));
    wrong.put("dấu cách", signed(PICTURE + "%20", 400, SECRET, PICTURE + " "));
    return wrong;
  }

  private void everyWrongLinkIs403WithoutReachingRustfs(String when) {
    var wrong = wrongLinks();
    int before = accessLog().size();

    wrong.forEach(
        (name, target) -> {
          var response = get(target);
          assertThat(response.statusCode()).as(when + ": " + name).isEqualTo(403);
          // Trang lỗi ngắn của Nginx, không có byte nào của file.
          assertThat(response.body().length).as(when + ": " + name).isLessThan(200);
        });

    assertThat(newLines(before, wrong.size()))
        .as(when)
        .hasSize(wrong.size())
        .allMatch(it -> it.endsWith(" - -"));
  }

  @Test
  @Order(1)
  void onlyTheRightLinkServesTheFileWhetherCachedOrNot() {
    everyWrongLinkIs403WithoutReachingRustfs("chưa có cache");

    var first = get(link(PICTURE));
    assertThat(first.statusCode()).isEqualTo(200);
    assertThat(first.body()).isEqualTo(DATA.get(PICTURE));
    assertThat(first.headers().firstValue("cache-control"))
        .contains("private, max-age=600, immutable");
    assertThat(first.headers().firstValue("content-type")).contains("image/jpeg");
    assertThat(first.headers().firstValue("x-content-type-options")).contains("nosniff");
    int before = accessLog().size();
    var cached = get(signed(PICTURE, 123, SECRET, PICTURE));
    assertThat(cached.body()).isEqualTo(DATA.get(PICTURE));
    assertThat(newLines(before, 1).getFirst()).contains(" HIT ");

    everyWrongLinkIs403WithoutReachingRustfs("đã có cache");
  }

  @Test
  @Order(2)
  void otherSpellingsOfTheSignedPathGiveThatFileOrNothing() {
    var query = link(PICTURE).substring(PICTURE.length());
    for (var target :
        List.of(
            "/voyager-chat/" + B + "/../" + A + "/2048.jpg",
            "/voyager-chat/" + B + "/%2e%2e/" + A + "/2048.jpg",
            "/voyager-chat//" + A + "/2048.jpg")) {
      var response = get(target + query);
      assertThat(response.statusCode()).as(target).isEqualTo(200);
      assertThat(response.body()).as(target).isEqualTo(DATA.get(PICTURE));
    }
    assertThat(get(PICTURE + "%00" + query).statusCode()).isEqualTo(400);
    for (var method : List.of("POST", "PUT", "DELETE", "PATCH", "OPTIONS")) {
      assertThat(call(CDN, method, link(PICTURE)).statusCode()).as(method).isEqualTo(403);
    }
    var head = call(CDN, "HEAD", link(VIDEO));
    assertThat(head.statusCode()).isEqualTo(200);
    assertThat(head.body()).isEmpty();
    assertThat(head.headers().firstValueAsLong("content-length")).hasValue(DATA.get(VIDEO).length);
  }

  @Test
  @Order(3)
  void rangesAreServedFromTheRightPlace() {
    var video = DATA.get(VIDEO);
    int size = video.length;
    for (var range : new int[][] {{0, 99}, {1_000_000, 1_200_000}, {size - 100, size - 1}}) {
      var response = get(link(VIDEO), "Range", "bytes=" + range[0] + "-" + range[1]);
      assertThat(response.statusCode()).isEqualTo(206);
      assertThat(response.body())
          .isEqualTo(Arrays.copyOfRange(video, range[0], range[1] + 1));
    }
    var tail = get(link(VIDEO), "Range", "bytes=-500");
    assertThat(tail.statusCode()).isEqualTo(206);
    assertThat(tail.body()).isEqualTo(Arrays.copyOfRange(video, size - 500, size));
    assertThat(get(link(VIDEO), "Range", "bytes=" + (size + 5) + "-").statusCode())
        .isEqualTo(416);
    var whole = get(link(VIDEO));
    assertThat(whole.body()).isEqualTo(video);
    assertThat(whole.headers().firstValue("accept-ranges")).contains("bytes");
  }

  @Test
  @Order(4)
  void nothingOfTheCallerReachesRustfsAndDeletedFilesAre404() throws Exception {
    var response =
        get(
            link(SMALL),
            "x-amz-acl",
            "public-read",
            "Authorization",
            "Bearer x",
            "Cookie",
            "a=b",
            "Origin",
            "http://localhost:5173");
    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.headers().firstValue("access-control-allow-origin")).isEmpty();
    var etag = response.headers().firstValue("etag").orElse("");
    assertThat(get(link(SMALL), "If-None-Match", etag).statusCode()).isEqualTo(304);
    var direct =
        HTTP.send(
            HttpRequest.newBuilder(URI.create(Rustfs.url(STORE) + PICTURE)).build(),
            HttpResponse.BodyHandlers.ofByteArray());
    assertThat(direct.statusCode()).isEqualTo(403);
    try (var s3 = Rustfs.client(STORE)) {
      s3.deleteObject(o -> o.bucket("voyager-chat").key(B + "/2048.jpg"));
    }
    assertThat(get(link(OTHER)).statusCode()).isEqualTo(404);

    var picture = new byte[90_000];
    new Random(2).nextBytes(picture);
    var path = "/voyager-chat/" + B + "/9.jpg";
    try (var s3 = Rustfs.client(STORE)) {
      upload(s3, path, picture);
    }
    var target = signed(path);
    var tasks = new ArrayList<Callable<Long>>();
    for (int i = 0; i < 50; i++) {
      tasks.add(
          () -> {
            long started = System.nanoTime();
            assertThat(get(target).body()).isEqualTo(picture);
            return HttpTestSupport.since(started).toMillis();
          });
    }
    var times = HttpTestSupport.together(tasks).stream().sorted().toList();
    System.out.println(
        "CDN, 50 người cùng mở một ảnh mới: giữa " + times.get(25) + " ms, lâu nhất "
            + times.getLast() + " ms");
  }

  @Test
  @Order(5)
  void rustfsStoppedThenBackAtAnotherAddress() {
    assertThat(get(link(PICTURE)).statusCode()).isEqualTo(200);
    var docker = STORE.getDockerClient();
    var before = address();
    docker.stopContainerCmd(STORE.getContainerId()).withTimeout(2).exec();
    try (var squatter = new GenericContainer<>(image()).withNetwork(NETWORK)) {
      assertThat(get(link(PICTURE)).body()).isEqualTo(DATA.get(PICTURE));
      long started = System.nanoTime();
      var down = get(link(FRESH));
      assertThat(down.statusCode()).isIn(502, 504);
      assertThat(HttpTestSupport.since(started)).isLessThan(Duration.ofSeconds(5));
      // Một container khác giữ địa chỉ cũ, để RustFS phải nhận địa chỉ mới.
      squatter.start();
      docker.startContainerCmd(STORE.getContainerId()).exec();
      assertThat(address()).isNotEqualTo(before);
      long back = System.nanoTime();
      HttpTestSupport.await(
          Duration.ofSeconds(40), () -> get(link(FRESH)).statusCode() == 200);
      System.out.println(
          "CDN thấy RustFS ở địa chỉ mới sau " + HttpTestSupport.since(back).toSeconds() + " s");
    }
  }

  private static String address() {
    return STORE
        .getDockerClient()
        .inspectContainerCmd(STORE.getContainerId())
        .exec()
        .getNetworkSettings()
        .getNetworks()
        .values()
        .iterator()
        .next()
        .getIpAddress();
  }

  /** TC-015: ba cỡ ảnh và video của bài, link do đúng lớp dựng JSON của bài sinh ra. */
  @Test
  @Order(5)
  void everyLinkOfAPostFileServesItsOwnFileAndNothingElse() {
    var links = new MediaLinks(new MediaLinkProperties(base(CDN), SECRET), new MutableClock());
    var asset = UUID.randomUUID();
    var picture =
        links.postFile(
            new AttachmentView(
                UUID.randomUUID(), AttachmentKind.IMAGE, AttachmentStatus.READY, asset, 1, 1,
                null, null));
    var movie =
        links.postFile(
            new AttachmentView(
                UUID.randomUUID(), AttachmentKind.VIDEO, AttachmentStatus.READY, asset, 1, 1, 1,
                null));
    var files = new LinkedHashMap<String, String>();
    files.put("480.jpg", picture.small());
    files.put("1080.jpg", picture.medium());
    files.put("2048.jpg", picture.large());
    files.put("poster.jpg", movie.small());
    files.put("720.mp4", movie.large());
    assertThat(movie.medium()).isNull();
    try (var s3 = Rustfs.client(STORE)) {
      files.keySet().forEach(name -> upload(s3, "/voyager-chat/" + asset + "/" + name, name.getBytes()));
    }

    files.forEach(
        (name, link) -> {
          var target = link.substring(base(CDN).length());
          assertThat(new String(get(target).body())).as(name).isEqualTo(name);
          assertThat(get(target.substring(0, target.indexOf('?'))).statusCode()).isEqualTo(403);
          // Chữ ký của cỡ này không mở được cỡ khác.
          var other = target.replace("/" + name, name.equals("480.jpg") ? "/1080.jpg" : "/480.jpg");
          assertThat(get(other).statusCode()).as(name).isEqualTo(403);
        });
  }

  @Test
  @Order(6)
  void theLogNeverHoldsASignature() {
    assertThat(CDN.getLogs())
        .isNotBlank()
        .doesNotContain("?e=")
        .doesNotContainPattern("[0-9a-f]{64}");
  }

  @Test
  @Order(7)
  void withoutASecretEveryLinkIsRefused() {
    for (var secret : new String[] {null, ""}) {
      try (var cdn = nginx(secret)) {
        cdn.start();
        for (var key : List.of(SECRET, "", "undefined")) {
          var target = signed(PICTURE, 400, key, PICTURE);
          assertThat(call(cdn, "GET", target).statusCode()).isEqualTo(403);
        }
      }
    }
  }
}
