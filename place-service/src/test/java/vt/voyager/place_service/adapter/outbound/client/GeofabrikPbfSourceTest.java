package vt.voyager.place_service.adapter.outbound.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import vt.voyager.place_service.domain.exception.IngestFailedException;

/** TC-018: tải qua chuyển hướng, kiểm md5, dùng lại file đã có; HTTP server giả cục bộ (NFR-004). */
class GeofabrikPbfSourceTest {
  private static final byte[] BODY = "fake pbf content".getBytes();
  private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-26T00:00:00Z"), ZoneOffset.UTC);

  @TempDir Path dir;
  private HttpServer server;
  private final List<String> requests = new CopyOnWriteArrayList<>();
  private volatile String md5 = md5(BODY);
  private volatile int pbfStatus = 200;
  private volatile String userAgent;

  @BeforeEach
  void start() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/",
        exchange -> {
          String path = exchange.getRequestURI().getPath();
          requests.add(path);
          userAgent = exchange.getRequestHeaders().getFirst("User-Agent");
          if (path.equals("/vietnam-latest.osm.pbf")) {
            exchange.getResponseHeaders().add("Location", "/vietnam-251226.osm.pbf");
            exchange.sendResponseHeaders(307, -1);
          } else if (path.equals("/vietnam-latest.osm.pbf.md5")) {
            byte[] text = (md5 + "  vietnam-latest.osm.pbf\n").getBytes();
            exchange.sendResponseHeaders(200, text.length);
            exchange.getResponseBody().write(text);
          } else if (path.equals("/vietnam-251226.osm.pbf") && pbfStatus == 200) {
            exchange.sendResponseHeaders(200, BODY.length);
            exchange.getResponseBody().write(BODY);
          } else {
            exchange.sendResponseHeaders(pbfStatus == 200 ? 404 : pbfStatus, -1);
          }
          exchange.close();
        });
    server.start();
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  private GeofabrikPbfSource source(Path sourceFile) {
    return new GeofabrikPbfSource(
        "http://127.0.0.1:" + server.getAddress().getPort() + "/vietnam-latest.osm.pbf",
        dir.resolve("work"),
        sourceFile,
        "Voyager/1.0 (place-ingest)",
        CLOCK);
  }

  @Test
  void downloadsFollowsTheRedirectAndReadsTheDateFromTheFileName() throws IOException {
    var file = source(null).prepare(null);
    assertThat(file.md5()).isEqualTo(md5(BODY));
    assertThat(file.sourceDate()).isEqualTo(LocalDate.of(2025, 12, 26));
    assertThat(Files.readAllBytes(file.path())).isEqualTo(BODY);
    assertThat(userAgent).isEqualTo("Voyager/1.0 (place-ingest)");
    try (var files = Files.list(dir.resolve("work"))) {
      assertThat(files.map(p -> p.getFileName().toString())).noneMatch(n -> n.endsWith(".part"));
    }
  }

  @Test
  void checksumMismatchFailsAndRemovesTheTemporaryFile() throws IOException {
    md5 = "0".repeat(32);
    assertThatThrownBy(() -> source(null).prepare(null))
        .isInstanceOf(IngestFailedException.class)
        .extracting(e -> ((IngestFailedException) e).code())
        .isEqualTo("CHECKSUM_MISMATCH");
    try (var files = Files.list(dir.resolve("work"))) {
      assertThat(files).isEmpty();
    }
  }

  @Test
  void serverErrorIsADownloadFailure() {
    pbfStatus = 500;
    assertThatThrownBy(() -> source(null).prepare(null))
        .isInstanceOf(IngestFailedException.class)
        .hasMessageContaining("500")
        .extracting(e -> ((IngestFailedException) e).code())
        .isEqualTo("DOWNLOAD_FAILED");
  }

  @Test
  void invalidMd5FileOrUnreachableServerIsADownloadFailure() {
    md5 = "not-a-checksum";
    assertThatThrownBy(() -> source(null).prepare(null))
        .extracting(e -> ((IngestFailedException) e).code())
        .isEqualTo("DOWNLOAD_FAILED");
    server.stop(0);
    assertThatThrownBy(() -> source(null).prepare(null))
        .extracting(e -> ((IngestFailedException) e).code())
        .isEqualTo("DOWNLOAD_FAILED");
  }

  @Test
  void existingFileWithTheSameMd5IsReusedWithoutDownloading() {
    var first = source(null).prepare(null);
    requests.clear();
    var second = source(null).prepare(null);
    assertThat(second).isEqualTo(first);
    assertThat(requests).containsExactly("/vietnam-latest.osm.pbf.md5");
  }

  @Test
  void keepsAtMostTwoFiles() throws IOException {
    Path work = dir.resolve("work");
    Files.createDirectories(work);
    for (int i = 0; i < 3; i++) {
      Path old = Files.writeString(work.resolve("pbf-old" + i + ".osm.pbf"), "old");
      Files.setLastModifiedTime(old, FileTime.from(Instant.parse("2026-01-0" + (i + 1) + "T00:00:00Z")));
    }
    source(null).prepare(null);
    try (var files = Files.list(work)) {
      assertThat(files.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".osm.pbf")))
          .containsExactlyInAnyOrder("pbf-" + md5(BODY) + ".osm.pbf", "pbf-old2.osm.pbf");
    }
  }

  @Test
  void configuredSourceFileIsUsedWithoutAnyRequest() throws IOException {
    Path local = Files.write(dir.resolve("vietnam-251201.osm.pbf"), BODY);
    var file = source(local).prepare(null);
    assertThat(file.sourceDate()).isEqualTo(LocalDate.of(2025, 12, 1));
    assertThat(file.md5()).isEqualTo(md5(BODY));
    Path undated = Files.write(dir.resolve("fixture.osm.pbf"), BODY);
    Files.setLastModifiedTime(undated, FileTime.from(Instant.parse("2026-12-20T10:00:00Z")));
    assertThat(source(undated).prepare(null).sourceDate()).isEqualTo(LocalDate.of(2026, 12, 20));
    assertThat(requests).isEmpty();
    assertThatThrownBy(() -> source(dir.resolve("missing.osm.pbf")).prepare(null))
        .extracting(e -> ((IngestFailedException) e).code())
        .isEqualTo("DOWNLOAD_FAILED");
  }

  private static String md5(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(bytes));
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }
}
