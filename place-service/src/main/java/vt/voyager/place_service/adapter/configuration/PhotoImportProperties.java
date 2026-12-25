package vt.voyager.place_service.adapter.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Job nhập ảnh (FR-009). {@code contact} đi vào User-Agent theo chính sách của Wikimedia (ADR-005);
 * đặt qua cấu hình, không ghi cứng.
 */
@ConfigurationProperties("voyager.photos.import")
public record PhotoImportProperties(boolean enabled, String contact) {}
