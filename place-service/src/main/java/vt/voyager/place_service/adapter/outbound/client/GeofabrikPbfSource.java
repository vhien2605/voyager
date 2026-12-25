package vt.voyager.place_service.adapter.outbound.client;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import vt.voyager.place_service.domain.exception.IngestFailedException;
import vt.voyager.place_service.domain.port.PbfSource;
import vt.voyager.place_service.domain.value.IngestRun;
import vt.voyager.place_service.domain.value.PbfFile;

/**
 * Chuẩn bị file PBF (FR-004). Có {@code sourceFile} thì dùng file đó. Ngược lại đọc file {@code
 * .md5} trước; nếu {@code workDir} đã có file cùng md5 thì dùng lại, không tải. Tải vào file tạm,
 * kiểm md5 rồi mới đổi tên. Giữ tối đa {@link #KEEP_FILES} file trong {@code workDir}.
 */
public class GeofabrikPbfSource implements PbfSource {
  static final int KEEP_FILES = 2;
  private static final Pattern MD5 = Pattern.compile("^([0-9a-fA-F]{32})\\b");
  /** Tên file theo ngày của Geofabrik, ví dụ {@code vietnam-251226.osm.pbf}. */
  private static final Pattern DATED = Pattern.compile("-(\\d{6})\\.osm\\.pbf$");
  private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");

  private final HttpClient http;
  private final String downloadUrl;
  private final Path workDir;
  private final Path sourceFile;
  private final String userAgent;
  private final Clock clock;

  public GeofabrikPbfSource(
      String downloadUrl, Path workDir, Path sourceFile, String userAgent, Clock clock) {
    this.http =
        HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    this.downloadUrl = downloadUrl;
    this.workDir = workDir;
    this.sourceFile = sourceFile;
    this.userAgent = userAgent;
    this.clock = clock;
  }

  @Override
  public PbfFile prepare(IngestRun run) {
    if (sourceFile != null) {
      return local(sourceFile);
    }
    try {
      Files.createDirectories(workDir);
      String expected = fetchMd5();
      Path target = workDir.resolve("pbf-" + expected + ".osm.pbf");
      Path dateFile = workDir.resolve("pbf-" + expected + ".date");
      if (Files.isRegularFile(target) && md5(target).equals(expected)) {
        return new PbfFile(target, readDate(dateFile), expected);
      }
      return download(expected, target, dateFile);
    } catch (IOException e) {
      throw new IngestFailedException("DOWNLOAD_FAILED", "Lỗi khi tải: " + e.getMessage(), e);
    }
  }

  private PbfFile local(Path file) {
    if (!Files.isRegularFile(file)) {
      throw new IngestFailedException("DOWNLOAD_FAILED", "Không có file " + file.getFileName());
    }
    try {
      LocalDate date =
          dateFromName(file.getFileName().toString())
              .orElse(
                  LocalDate.ofInstant(Files.getLastModifiedTime(file).toInstant(), VIETNAM));
      return new PbfFile(file, date, md5(file));
    } catch (IOException e) {
      throw new IngestFailedException("DOWNLOAD_FAILED", "Không đọc được file nguồn", e);
    }
  }

  private String fetchMd5() throws IOException {
    HttpResponse<String> response = send(URI.create(downloadUrl + ".md5"), HttpResponse.BodyHandlers.ofString());
    var m = MD5.matcher(response.body().strip());
    if (!m.find()) {
      throw new IngestFailedException("DOWNLOAD_FAILED", "File md5 không hợp lệ");
    }
    return m.group(1).toLowerCase();
  }

  private PbfFile download(String expected, Path target, Path dateFile) throws IOException {
    Path part = Files.createTempFile(workDir, "download-", ".part");
    try {
      HttpResponse<InputStream> response =
          send(URI.create(downloadUrl), HttpResponse.BodyHandlers.ofInputStream());
      String actual;
      try (var in = new DigestInputStream(response.body(), digest())) {
        Files.copy(in, part, StandardCopyOption.REPLACE_EXISTING);
        actual = HexFormat.of().formatHex(in.getMessageDigest().digest());
      }
      if (!actual.equals(expected)) {
        throw new IngestFailedException(
            "CHECKSUM_MISMATCH", "md5 không khớp: mong đợi " + expected + ", nhận " + actual);
      }
      LocalDate date =
          dateFromName(response.uri().getPath())
              .or(() -> lastModified(response))
              .orElse(LocalDate.now(clock.withZone(VIETNAM)));
      Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
      Files.writeString(dateFile, date.toString());
      prune(target);
      return new PbfFile(target, date, expected);
    } finally {
      Files.deleteIfExists(part);
    }
  }

  private <T> HttpResponse<T> send(URI uri, HttpResponse.BodyHandler<T> handler)
      throws IOException {
    var request =
        HttpRequest.newBuilder(uri).header("User-Agent", userAgent).timeout(Duration.ofMinutes(30)).GET().build();
    HttpResponse<T> response;
    try {
      response = http.send(request, handler);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IOException("Bị ngắt khi tải", e);
    }
    if (response.statusCode() / 100 != 2) {
      if (response.body() instanceof InputStream body) {
        body.close();
      }
      throw new IngestFailedException(
          "DOWNLOAD_FAILED", "HTTP " + response.statusCode() + " từ " + uri.getHost());
    }
    return response;
  }

  /** Giữ {@link #KEEP_FILES} file PBF mới nhất (kể cả file vừa tải). */
  private void prune(Path keep) throws IOException {
    List<Path> files;
    try (Stream<Path> list = Files.list(workDir)) {
      files =
          list.filter(p -> p.getFileName().toString().endsWith(".osm.pbf"))
              .sorted(Comparator.comparing(GeofabrikPbfSource::modified).reversed())
              .toList();
    }
    int kept = 1;
    for (Path file : files) {
      if (file.equals(keep)) {
        continue;
      }
      if (kept < KEEP_FILES) {
        kept++;
        continue;
      }
      Files.deleteIfExists(file);
      Files.deleteIfExists(file.resolveSibling(file.getFileName().toString().replace(".osm.pbf", ".date")));
    }
  }

  private static long modified(Path file) {
    try {
      return Files.getLastModifiedTime(file).toMillis();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private LocalDate readDate(Path dateFile) throws IOException {
    return Files.isRegularFile(dateFile)
        ? LocalDate.parse(Files.readString(dateFile).strip())
        : LocalDate.now(clock.withZone(VIETNAM));
  }

  static Optional<LocalDate> dateFromName(String name) {
    var m = DATED.matcher(name);
    if (!m.find()) {
      return Optional.empty();
    }
    return Optional.of(LocalDate.parse(m.group(1), DateTimeFormatter.ofPattern("yyMMdd")));
  }

  private static Optional<LocalDate> lastModified(HttpResponse<?> response) {
    return response
        .headers()
        .firstValue("Last-Modified")
        .map(v -> ZonedDateTime.parse(v, DateTimeFormatter.RFC_1123_DATE_TIME))
        .map(t -> t.withZoneSameInstant(ZoneOffset.UTC).toLocalDate());
  }

  static String md5(Path file) throws IOException {
    try (var in = new DigestInputStream(Files.newInputStream(file), digest())) {
      in.transferTo(java.io.OutputStream.nullOutputStream());
      return HexFormat.of().formatHex(in.getMessageDigest().digest());
    }
  }

  private static MessageDigest digest() {
    try {
      return MessageDigest.getInstance("MD5");
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
