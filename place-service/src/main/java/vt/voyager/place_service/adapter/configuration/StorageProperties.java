package vt.voyager.place_service.adapter.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Bucket ảnh của Place (ADR-005). {@code publicUrl} là gốc URL trình duyệt dùng để tải ảnh;
 * {@code initialize} tắt việc tạo bucket lúc khởi động (dùng trong test không có storage).
 */
@ConfigurationProperties("voyager.storage")
public record StorageProperties(
    String endpoint,
    String publicUrl,
    String accessKey,
    String secretKey,
    String bucket,
    boolean initialize) {}
