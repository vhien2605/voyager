package vt.voyager.eureka_server;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cloud.netflix.eureka.server.EurekaServerConfigBean;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class EurekaServerApplicationTests {

  @LocalServerPort int port;

  /** C-04: registry không xác thực nên chỉ được nghe trên máy này. */
  @Test
  void listensOnTheLoopbackOnly(@Value("${server.address:}") String address) {
    assertThat(address).isEqualTo("127.0.0.1");
  }

  /** EC-007: cache của registry không được giấu instance mới quá vài giây. */
  @Test
  void refreshesWhatClientsReadEveryFiveSeconds(@Autowired EurekaServerConfigBean config) {
    assertThat(config.getResponseCacheUpdateIntervalMs()).isEqualTo(5_000);
  }

  @Test
  void servesTheRegistry() throws Exception {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/eureka/apps"))
            .header("Accept", "application/json")
            .build();

    var response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body()).contains("applications");
  }
}
