package vt.voyager.place_service.adapter.configuration;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AnonymousCredentialsProvider;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.http.apache5.Apache5HttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

@Configuration
@EnableConfigurationProperties({StorageProperties.class, PhotoImportProperties.class})
public class StorageConfig {

  @Bean
  S3Client s3Client(StorageProperties storage) {
    return S3Client.builder()
        .endpointOverride(URI.create(storage.endpoint()))
        .region(Region.US_EAST_1)
        .credentialsProvider(credentials(storage))
        .forcePathStyle(true)
        // Storage treo thì job không được giữ khoá DB vô hạn; tổng gồm cả lần SDK tự thử lại.
        .httpClientBuilder(
            Apache5HttpClient.builder()
                .connectionTimeout(Duration.ofSeconds(1))
                .socketTimeout(Duration.ofSeconds(5)))
        .overrideConfiguration(c -> c.apiCallTimeout(Duration.ofSeconds(15)))
        .build();
  }

  /**
   * Chưa đặt khoá thì vẫn khởi động: trang Place chạy, chỉ việc ghi ảnh thất bại và được thử lại
   * (EC-013).
   */
  static AwsCredentialsProvider credentials(StorageProperties storage) {
    if (isBlank(storage.accessKey()) || isBlank(storage.secretKey())) {
      return AnonymousCredentialsProvider.create();
    }
    return StaticCredentialsProvider.create(
        AwsBasicCredentials.create(storage.accessKey(), storage.secretKey()));
  }

  private static boolean isBlank(String value) {
    return value == null || value.isBlank();
  }
}
