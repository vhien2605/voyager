package vt.voyager.place_service.adapter.configuration;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Job nhập ảnh (FR-009). {@code contact} đi vào User-Agent theo chính sách của Wikimedia (ADR-005);
 * đặt qua cấu hình, không ghi cứng. {@code allowedUrlPrefixes} rỗng thì mọi nguồn được tải; e2e đặt
 * về server Commons giả để job không gọi mạng thật (C-18, place-coverage TASK-005).
 */
@ConfigurationProperties("voyager.photos.import")
public record PhotoImportProperties(boolean enabled, String contact, List<String> allowedUrlPrefixes) {
  public PhotoImportProperties {
    allowedUrlPrefixes =
        allowedUrlPrefixes == null
            ? List.of()
            : allowedUrlPrefixes.stream().filter(p -> p != null && !p.isBlank()).map(String::strip).toList();
  }
}
