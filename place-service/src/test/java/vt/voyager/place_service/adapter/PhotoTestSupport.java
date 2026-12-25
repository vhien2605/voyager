package vt.voyager.place_service.adapter;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import software.amazon.awssdk.services.s3.S3Client;
import vt.voyager.place_service.application.port.inbound.PhotoImportPort;

/**
 * TC-017…TC-021: rustfs thật (cùng bản của infra/compose.yaml), HTTP giả làm nguồn ảnh, DB chỉ có
 * dữ liệu của test. Job tự chạy bị tắt; test gọi {@link PhotoImportPort#runOnce} trực tiếp.
 */
public abstract class PhotoTestSupport extends EmptyCatalogTestSupport {

  public static final String BUCKET = "voyager-places";

  @SuppressWarnings("resource")
  static final GenericContainer<?> STORAGE =
      new GenericContainer<>("rustfs/rustfs:1.0.1")
          .withEnv("RUSTFS_ACCESS_KEY", "testaccess")
          .withEnv("RUSTFS_SECRET_KEY", "testsecret123")
          .withExposedPorts(9000)
          .waitingFor(Wait.forHttp("/health").forPort(9000));

  /** Nguồn ảnh giả: đường dẫn → phản hồi. Ghi lại mọi request kèm User-Agent. */
  protected static final Map<String, FakeResponse> SOURCE = new ConcurrentHashMap<>();

  protected static final List<String[]> SOURCE_REQUESTS = new CopyOnWriteArrayList<>();
  static final HttpServer SOURCE_SERVER;

  static {
    STORAGE.start();
    try {
      SOURCE_SERVER = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
    SOURCE_SERVER.setExecutor(java.util.concurrent.Executors.newFixedThreadPool(8));
    SOURCE_SERVER.createContext(
        "/",
        exchange -> {
          String path = exchange.getRequestURI().getPath();
          SOURCE_REQUESTS.add(new String[] {path, exchange.getRequestHeaders().getFirst("User-Agent")});
          FakeResponse response = SOURCE.getOrDefault(path, new FakeResponse(404, "text/plain", new byte[0], 0));
          if (response.delayMillis() > 0) {
            try {
              Thread.sleep(response.delayMillis());
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
            }
          }
          exchange.getResponseHeaders().add("Content-Type", response.contentType());
          byte[] body = response.body();
          exchange.sendResponseHeaders(response.status(), body.length == 0 ? -1 : body.length);
          if (body.length > 0) {
            try (var out = exchange.getResponseBody()) {
              out.write(body);
            }
          }
          exchange.close();
        });
    SOURCE_SERVER.start();
  }

  @DynamicPropertySource
  static void storage(DynamicPropertyRegistry registry) {
    String endpoint = storageUrl();
    registry.add("voyager.storage.endpoint", () -> endpoint);
    registry.add("voyager.storage.public-url", () -> endpoint);
    registry.add("voyager.storage.access-key", () -> "testaccess");
    registry.add("voyager.storage.secret-key", () -> "testsecret123");
    registry.add("voyager.storage.initialize", () -> "true");
    registry.add("voyager.photos.import.contact", () -> "test-contact");
  }

  public static String storageUrl() {
    return "http://" + STORAGE.getHost() + ":" + STORAGE.getMappedPort(9000);
  }

  protected static String sourceUrl(String path) {
    return "http://127.0.0.1:" + SOURCE_SERVER.getAddress().getPort() + path;
  }

  @Autowired protected PhotoImportPort importer;
  @Autowired protected S3Client s3;

  @BeforeEach
  void resetSource() {
    SOURCE.clear();
    SOURCE_REQUESTS.clear();
  }

  /** Byte cố định do test tạo, mở đầu bằng chữ ký JPEG. */
  protected static byte[] jpeg(int size, int seed) {
    byte[] bytes = new byte[size];
    for (int i = 0; i < size; i++) {
      bytes[i] = (byte) ((i * 31 + seed) & 0xff);
    }
    bytes[0] = (byte) 0xFF;
    bytes[1] = (byte) 0xD8;
    return bytes;
  }

  protected void insertPhoto(UUID placeId, UUID photoId, int position, String thumbPath, String displayPath) {
    jdbc.update(
        "insert into place_photos(id, place_id, position, source, source_page_url, thumb_source_url,"
            + " display_source_url, author, license, license_url)"
            + " values (?, ?, ?, 'WIKIMEDIA_COMMONS', ?, ?, ?, 'Nguyễn A', 'CC-BY-SA-4.0', ?)",
        photoId,
        placeId,
        position,
        "https://commons.wikimedia.org/wiki/File:Test-" + photoId + ".jpg",
        sourceUrl(thumbPath),
        sourceUrl(displayPath),
        "https://creativecommons.org/licenses/by-sa/4.0/");
  }

  protected Map<String, Object> photoRow(UUID photoId) {
    return jdbc.queryForMap(
        "select status, thumb_key, display_key, attempts, last_error from place_photos where id = ?",
        photoId);
  }

  protected List<String> requestedPaths() {
    return SOURCE_REQUESTS.stream().map(r -> r[0]).toList();
  }

  public record FakeResponse(int status, String contentType, byte[] body, long delayMillis) {
    public static FakeResponse image(byte[] body) {
      return new FakeResponse(200, "image/jpeg", body, 0);
    }
  }
}
