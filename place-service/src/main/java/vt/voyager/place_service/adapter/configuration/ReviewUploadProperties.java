package vt.voyager.place_service.adapter.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Bucket file gốc người viết tải lên; địa chỉ và khoá kho lấy từ {@link StorageProperties}. */
@ConfigurationProperties("voyager.review-uploads")
public record ReviewUploadProperties(String bucket) {}
