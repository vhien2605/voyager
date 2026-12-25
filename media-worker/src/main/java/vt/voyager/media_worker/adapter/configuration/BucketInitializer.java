package vt.voyager.media_worker.adapter.configuration;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.BucketAlreadyOwnedByYouException;
import software.amazon.awssdk.services.s3.model.ExpirationStatus;
import software.amazon.awssdk.services.s3.model.LifecycleRule;

/** Bucket tải lên là riêng tư và tự xoá sau một ngày; bucket ảnh chỉ cho đọc từng file. */
@Component
@RequiredArgsConstructor
public class BucketInitializer implements ApplicationRunner {
  private final S3Client s3;
  private final StorageProperties storage;

  @Override
  public void run(ApplicationArguments args) {
    create(storage.uploadBucket());
    create(storage.mediaBucket());
    // Không đặt policy: chỉ đọc được khi có chữ ký.
    create(StorageProperties.CHAT_BUCKET);
    s3.putBucketLifecycleConfiguration(
        b ->
            b.bucket(storage.uploadBucket())
                .lifecycleConfiguration(
                    c ->
                        c.rules(
                            LifecycleRule.builder()
                                .id("expire-uploads")
                                .status(ExpirationStatus.ENABLED)
                                .filter(f -> f.prefix(""))
                                .expiration(e -> e.days(1))
                                .build())));
    s3.putBucketPolicy(
        b ->
            b.bucket(storage.mediaBucket())
                .policy(
                    """
                    {"Version":"2012-10-17","Statement":[{"Effect":"Allow",
                     "Principal":{"AWS":["*"]},"Action":["s3:GetObject"],
                     "Resource":["arn:aws:s3:::%s/*"]}]}"""
                        .formatted(storage.mediaBucket())));
  }

  private void create(String bucket) {
    try {
      s3.createBucket(b -> b.bucket(bucket));
    } catch (BucketAlreadyOwnedByYouException ignored) {
      // đã tạo ở lần chạy trước
    }
  }
}
