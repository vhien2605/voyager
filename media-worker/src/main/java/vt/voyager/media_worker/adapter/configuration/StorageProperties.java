package vt.voyager.media_worker.adapter.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("voyager.storage")
public record StorageProperties(
    String endpoint,
    String publicUrl,
    String accessKey,
    String secretKey,
    String uploadBucket,
    String mediaBucket) {}
