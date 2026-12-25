package vt.voyager.place_service.adapter.configuration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.BucketAlreadyOwnedByYouException;

/**
 * Tạo bucket {@code voyager-places} với chính sách chỉ cho đọc từng file (ADR-005). Storage chưa
 * sẵn sàng thì chỉ ghi cảnh báo: trang Place vẫn chạy, ảnh dùng ảnh mặc định.
 */
@Component
public class PlaceBucketInitializer implements ApplicationRunner {
  private static final Logger log = LoggerFactory.getLogger(PlaceBucketInitializer.class);

  private final S3Client s3;
  private final StorageProperties storage;

  public PlaceBucketInitializer(S3Client s3, StorageProperties storage) {
    this.s3 = s3;
    this.storage = storage;
  }

  @Override
  public void run(ApplicationArguments args) {
    if (!storage.initialize()) {
      return;
    }
    String bucket = storage.bucket();
    try {
      try {
        s3.createBucket(b -> b.bucket(bucket));
      } catch (BucketAlreadyOwnedByYouException ignored) {
        // đã tạo ở lần chạy trước
      }
      s3.putBucketPolicy(
          b ->
              b.bucket(bucket)
                  .policy(
                      """
                      {"Version":"2012-10-17","Statement":[{"Effect":"Allow",
                       "Principal":{"AWS":["*"]},"Action":["s3:GetObject"],
                       "Resource":["arn:aws:s3:::%s/*"]}]}"""
                          .formatted(bucket)));
    } catch (SdkException e) {
      log.warn("Chưa tạo được bucket {}: {}", bucket, e.getMessage());
    }
  }
}
