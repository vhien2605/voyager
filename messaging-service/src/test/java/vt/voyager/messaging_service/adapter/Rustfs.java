package vt.voyager.messaging_service.adapter;

import java.net.URI;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/** RustFS thật cho test, cùng phiên bản với infra/compose.yaml. */
public final class Rustfs {
  public static final String ACCESS_KEY = "testaccess";
  public static final String SECRET_KEY = "testsecret123";

  private Rustfs() {}

  public static GenericContainer<?> container() {
    return new GenericContainer<>("rustfs/rustfs:1.0.1")
        .withEnv("RUSTFS_ACCESS_KEY", ACCESS_KEY)
        .withEnv("RUSTFS_SECRET_KEY", SECRET_KEY)
        .withExposedPorts(9000)
        .waitingFor(Wait.forHttp("/health").forPort(9000));
  }

  public static String url(GenericContainer<?> rustfs) {
    return "http://" + rustfs.getHost() + ":" + rustfs.getMappedPort(9000);
  }

  public static S3Client client(GenericContainer<?> rustfs) {
    return S3Client.builder()
        .endpointOverride(URI.create(url(rustfs)))
        .region(Region.US_EAST_1)
        .credentialsProvider(
            StaticCredentialsProvider.create(
                AwsBasicCredentials.create(ACCESS_KEY, SECRET_KEY)))
        .forcePathStyle(true)
        .build();
  }

  public static void createBuckets(GenericContainer<?> rustfs) {
    try (var s3 = client(rustfs)) {
      s3.createBucket(b -> b.bucket("voyager-uploads"));
    }
  }
}
