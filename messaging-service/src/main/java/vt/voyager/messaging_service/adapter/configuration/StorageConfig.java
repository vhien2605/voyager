package vt.voyager.messaging_service.adapter.configuration;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Configuration
@EnableConfigurationProperties({StorageProperties.class, MediaLinkProperties.class})
public class StorageConfig {
  private static final S3Configuration PATH_STYLE =
      S3Configuration.builder().pathStyleAccessEnabled(true).build();
  /** Kho đứng im thì bỏ sau chừng này (trả 503), không giữ thread của request. */
  private static final Duration CALL_TIMEOUT = Duration.ofSeconds(3);

  @Bean
  S3Client s3Client(StorageProperties storage) {
    return S3Client.builder()
        .endpointOverride(URI.create(storage.endpoint()))
        .region(Region.US_EAST_1)
        .credentialsProvider(credentials(storage))
        .serviceConfiguration(PATH_STYLE)
        .overrideConfiguration(o -> o.apiCallTimeout(CALL_TIMEOUT))
        .build();
  }

  @Bean
  S3Presigner s3Presigner(StorageProperties storage) {
    return S3Presigner.builder()
        .endpointOverride(URI.create(storage.endpoint()))
        .region(Region.US_EAST_1)
        .credentialsProvider(credentials(storage))
        .serviceConfiguration(PATH_STYLE)
        .build();
  }

  private static StaticCredentialsProvider credentials(StorageProperties storage) {
    // Chưa cấu hình thì vẫn khởi động được; API file trả 503, phần nhắn chữ chạy bình thường.
    String secret =
        storage.secretKey() == null || storage.secretKey().isBlank()
            ? "chua-cau-hinh"
            : storage.secretKey();
    return StaticCredentialsProvider.create(
        AwsBasicCredentials.create(storage.accessKey(), secret));
  }
}
