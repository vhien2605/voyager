package vt.voyager.place_service.adapter.configuration;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Cấu hình Ingest Run ({@code voyager.ingest.*}, ADR-010, ADR-015). {@code adminToken} được trim;
 * ngắn hơn {@link #MIN_TOKEN_LENGTH} ký tự thì lệnh nội bộ bị tắt. {@code sourceFile} khác rỗng thì
 * dùng file đó thay vì tải (e2e, test).
 */
@ConfigurationProperties("voyager.ingest")
public record IngestProperties(
    boolean enabled,
    String adminToken,
    Duration pollInterval,
    Duration staleAfter,
    String downloadUrl,
    String workDir,
    String sourceFile,
    double matchDistanceM,
    double similarNameThreshold,
    String contact) {
  public static final int MIN_TOKEN_LENGTH = 32;

  /** Token đã trim, hoặc {@code null} khi lệnh nội bộ bị tắt. */
  public String effectiveToken() {
    return effectiveToken(adminToken);
  }

  public static String effectiveToken(String raw) {
    String token = raw == null ? "" : raw.strip();
    return token.length() < MIN_TOKEN_LENGTH ? null : token;
  }

  public boolean hasSourceFile() {
    return sourceFile != null && !sourceFile.isBlank();
  }

  public String userAgent() {
    return "Voyager/1.0 (place-ingest"
        + (contact == null || contact.isBlank() ? "" : "; +" + contact.strip())
        + ")";
  }
}
