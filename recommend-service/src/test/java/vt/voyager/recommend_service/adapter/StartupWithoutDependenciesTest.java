package vt.voyager.recommend_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;

/** Elasticsearch, RabbitMQ, messaging-service, Keycloak và Eureka đều chưa chạy. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "eureka.client.service-url.defaultZone=http://localhost:1/eureka",
      "voyager.keycloak.base-url=http://localhost:1",
      "spring.elasticsearch.uris=http://localhost:1",
      "spring.rabbitmq.port=1",
      "voyager.reconcile.tick=200ms",
      "voyager.posts.tick=200ms",
      "voyager.hashtags.tick=200ms",
      "voyager.people.tick=200ms"
    })
@Import(TestKeys.class)
@DirtiesContext
class StartupWithoutDependenciesTest {
  @LocalServerPort int port;

  @Test
  void theServiceStartsStaysUpAndSaysSearchIsUnavailable() throws Exception {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/internal/search/messages"))
            .header("Authorization", "Bearer " + TestKeys.token("search.internal.read"))
            .header("Content-Type", "application/json")
            .POST(
                HttpRequest.BodyPublishers.ofString(
                    "{\"query\":\"abc\",\"conversationIds\":[],\"after\":null,\"size\":1}"))
            .build();
    var http = HttpClient.newHttpClient();
    // Vài lượt đối chiếu theo lịch đã hỏng mà service vẫn trả lời.
    Thread.sleep(1_000);

    var response = http.send(request, HttpResponse.BodyHandlers.ofString());

    assertThat(response.statusCode()).isEqualTo(503);
    assertThat(response.body()).contains("SEARCH_UNAVAILABLE");
  }

  @Test
  void postAndHashtagSearchAreUnavailableToo() throws Exception {
    var http = HttpClient.newHttpClient();
    var bodies =
        java.util.Map.of(
            "posts",
            "{\"words\":[\"abc\"],\"viewerId\":\"00000000-0000-0000-0000-000000000001\","
                + "\"friendIds\":[],\"excludedAuthorIds\":[],\"after\":null,\"size\":1}",
            "trending",
            "{\"excludedTags\":[],\"minPeople\":3,\"size\":5}",
            "people",
            "{\"text\":\"abc\",\"excludedUserIds\":[],\"from\":0,\"size\":1}");
    for (var entry : bodies.entrySet()) {
      var request =
          HttpRequest.newBuilder(
                  URI.create("http://localhost:" + port + "/internal/search/" + entry.getKey()))
              .header("Authorization", "Bearer " + TestKeys.token("search.internal.read"))
              .header("Content-Type", "application/json")
              .POST(HttpRequest.BodyPublishers.ofString(entry.getValue()))
              .build();

      var response = http.send(request, HttpResponse.BodyHandlers.ofString());

      assertThat(response.statusCode()).as(entry.getKey()).isEqualTo(503);
      assertThat(response.body()).contains("SEARCH_UNAVAILABLE");
    }
  }
}
