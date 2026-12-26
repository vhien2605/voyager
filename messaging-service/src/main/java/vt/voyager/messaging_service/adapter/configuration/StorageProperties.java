package vt.voyager.messaging_service.adapter.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("voyager.storage")
public record StorageProperties(
    String endpoint, String accessKey, String secretKey, String uploadBucket) {}
