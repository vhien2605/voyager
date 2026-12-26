package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import software.amazon.awssdk.core.sync.RequestBody;
import vt.voyager.place_service.adapter.configuration.PlaceBucketInitializer;

/** TC-021: bucket {@code voyager-places} chỉ cho đọc từng file khi không xác thực (ADR-005). */
class PlaceBucketIntegrationTest extends PhotoTestSupport {

  @Autowired PlaceBucketInitializer initializer;
  final HttpClient anonymous = HttpClient.newHttpClient();

  @Test
  void bucketAllowsAnonymousReadsOfOneFileOnly() throws Exception {
    assertThatCode(() -> s3.headBucket(b -> b.bucket(BUCKET))).doesNotThrowAnyException();
    s3.putObject(b -> b.bucket(BUCKET).key("probe/one.txt").contentType("text/plain"), RequestBody.fromString("ok"));

    assertThat(status("GET", "/" + BUCKET + "/probe/one.txt")).isEqualTo(200);
    assertThat(status("GET", "/" + BUCKET + "?list-type=2")).isEqualTo(403);
    assertThat(status("PUT", "/" + BUCKET + "/probe/two.txt")).isEqualTo(403);
  }

  @Test
  void startingAgainIsHarmless() {
    assertThatCode(() -> initializer.run(null)).doesNotThrowAnyException();
    assertThatCode(() -> s3.headBucket(b -> b.bucket(BUCKET))).doesNotThrowAnyException();
  }

  private int status(String method, String path) throws Exception {
    var request =
        HttpRequest.newBuilder(URI.create(storageUrl() + path))
            .method(method, HttpRequest.BodyPublishers.ofString(method.equals("PUT") ? "x" : ""))
            .build();
    return anonymous.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
  }
}
