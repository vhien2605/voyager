package vt.voyager.recommend_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.elasticsearch.ElasticsearchContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.recommend_service.adapter.inbound.facade.MessageSyncFacade;
import vt.voyager.recommend_service.domain.aggregate.SyncMark;
import vt.voyager.recommend_service.domain.repository.SyncMarkRepository;

/** Elasticsearch và RabbitMQ thật, messaging-service giả; một bộ cho mọi lớp test. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "eureka.client.enabled=false",
      // Chỉ lượt lúc khởi động chạy theo lịch; test tự gọi các lượt sau.
      "voyager.reconcile.tick=1h",
      "voyager.reconcile.interval=0s",
      "voyager.purge.pause=2s",
      "voyager.purge.attempts=60",
      "voyager.events.retry.delay=200ms",
      // Như trên, cho các lượt đọc bài và hashtag.
      "voyager.posts.tick=1h",
      "voyager.hashtags.tick=1h",
      // Lượt nào test gọi cũng tới hạn.
      "voyager.hashtags.interval=0s",
      "voyager.people.tick=1h",
      "voyager.publishing.retry-delay=200ms"
    })
@Import(TestKeys.class)
abstract class SearchTestSupport {
  static final String EXCHANGE = "voyager.messaging";
  static final String QUEUE = "recommend.messages.q";
  static final String SEARCH_SCOPE = "search.internal.read";

  static final ElasticsearchContainer ELASTICSEARCH =
      new ElasticsearchContainer("docker.elastic.co/elasticsearch/elasticsearch:9.5.7")
          .withEnv("xpack.security.enabled", "false")
          .withEnv("ES_JAVA_OPTS", "-Xms512m -Xmx512m")
          // Ổ đĩa máy test gần đầy không được làm chỉ mục chuyển sang chỉ đọc.
          .withEnv("cluster.routing.allocation.disk.threshold_enabled", "false")
          // Mặc định 60 giây, không đủ khi máy đang bận việc khác.
          .withStartupTimeout(Duration.ofMinutes(3));

  static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4.1-management-alpine");
  static final FakeMessagingService MESSAGING = new FakeMessagingService();
  static final FakeCommunityService COMMUNITY = new FakeCommunityService();
  static final FakeUserService USERS = new FakeUserService();

  static {
    ELASTICSEARCH.start();
    RABBIT.start();
  }

  @DynamicPropertySource
  static void dependencies(DynamicPropertyRegistry registry) {
    registry.add(
        "spring.elasticsearch.uris", () -> "http://" + ELASTICSEARCH.getHttpHostAddress());
    registry.add("spring.rabbitmq.host", RABBIT::getHost);
    registry.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
    registry.add("spring.rabbitmq.username", RABBIT::getAdminUsername);
    registry.add("spring.rabbitmq.password", RABBIT::getAdminPassword);
    registry.add("voyager.keycloak.base-url", MESSAGING::url);
    registry.add(
        "spring.cloud.discovery.client.simple.instances.messaging-service[0].uri", MESSAGING::url);
    registry.add(
        "spring.cloud.discovery.client.simple.instances.community-service[0].uri", COMMUNITY::url);
    registry.add(
        "spring.cloud.discovery.client.simple.instances.user-service[0].uri", USERS::url);
  }

  @LocalServerPort int port;
  @Autowired ElasticsearchClient elasticsearch;
  @Autowired RabbitTemplate rabbit;
  @Autowired MessageSyncFacade sync;
  @Autowired SyncMarkRepository marks;
  final JsonMapper json = JsonMapper.builder().build();
  final HttpClient http = HttpClient.newHttpClient();

  /** Nguồn trống, chỉ mục dựng lại xong và trống. */
  @BeforeEach
  void emptyIndex() {
    MESSAGING.reset();
    var admin = new RabbitAdmin(rabbit);
    await("hàng việc đã khai", () -> admin.getQueueInfo(QUEUE) != null);
    await("hàng việc trống", () -> depth(QUEUE) == 0 && depth(QUEUE + ".retry") == 0);
    admin.purgeQueue(QUEUE + ".dlq");
    await("lượt lúc khởi động xong", this::ready);
    var mark = SyncMark.unknown("messaging-service");
    marks.save(mark);
    sync.reconcile();
    assertThat(ready()).isTrue();
    MESSAGING.changesSince.clear();
    MESSAGING.lookups.set(0);
    MESSAGING.largestLookup.set(0);
  }

  boolean ready() {
    return marks.find("messaging-service").map(SyncMark::isReady).orElse(false);
  }

  long depth(String queue) {
    var info = new RabbitAdmin(rabbit).getQueueInfo(queue);
    return info == null ? 0 : info.getMessageCount();
  }

  static void await(String what, BooleanSupplier condition) {
    long end = System.nanoTime() + Duration.ofSeconds(60).toNanos();
    while (!condition.getAsBoolean()) {
      if (System.nanoTime() > end) {
        throw new AssertionError("Chờ quá lâu: " + what);
      }
      sleep(50);
    }
  }

  static void sleep(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  void publish(String type, Map<String, Object> payload) {
    var envelope = new LinkedHashMap<String, Object>();
    envelope.put("eventId", UUID.randomUUID().toString());
    envelope.put("type", type);
    envelope.put("version", 1);
    envelope.put("occurredAt", Instant.now().toString());
    envelope.put("source", "messaging-service");
    envelope.put("payload", payload);
    publishRaw(type, json.writeValueAsString(envelope));
  }

  void publishRaw(String routingKey, String body) {
    rabbit.send(
        EXCHANGE,
        routingKey,
        MessageBuilder.withBody(body.getBytes(StandardCharsets.UTF_8))
            .setContentType("application/json")
            .build());
  }

  void created(FakeMessagingService.Key key) {
    publish("chat.message.created", event(key));
  }

  void changed(FakeMessagingService.Key key) {
    publish("chat.message.changed", event(key));
  }

  void conversationRemoved(UUID conversation) {
    publish("search.conversation.removed", Map.of("conversationId", conversation.toString()));
  }

  private static Map<String, Object> event(FakeMessagingService.Key key) {
    return Map.of(
        "conversationId", key.conversationId().toString(),
        "seq", key.seq(),
        "recipientIds", List.of(UUID.randomUUID().toString()));
  }

  /** Mọi mã tin đang có trong chỉ mục. */
  java.util.Set<String> indexed() {
    try {
      elasticsearch.indices().refresh(r -> r.index("messages"));
      var found =
          elasticsearch.search(
              s -> s.index("messages").size(10_000).source(src -> src.fetch(false)), Map.class);
      return found.hits().hits().stream().map(h -> h.id()).collect(Collectors.toSet());
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  java.util.Set<String> liveAtSource() {
    return MESSAGING.messages.values().stream()
        .filter(it -> it.text() != null)
        .map(it -> it.key().id())
        .collect(Collectors.toSet());
  }

  HttpResponse<String> send(String token, String body) {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/internal/search/messages"))
            .timeout(Duration.ofSeconds(30))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body));
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
    try {
      return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    } catch (IOException | InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  static Map<String, Object> request(String query, int size, UUID... conversations) {
    var request = new LinkedHashMap<String, Object>();
    request.put("query", query);
    request.put("conversationIds", List.of(conversations).stream().map(UUID::toString).toList());
    request.put("after", null);
    request.put("size", size);
    return request;
  }

  HttpResponse<String> search(Map<String, Object> request) {
    return send(TestKeys.token(SEARCH_SCOPE), json.writeValueAsString(request));
  }

  /** Mã tin theo thứ tự trả về, sau khi chỉ mục đã làm mới. */
  List<String> find(String query, UUID... conversations) {
    try {
      elasticsearch.indices().refresh(r -> r.index("messages"));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    var response = search(request(query, 50, conversations));
    assertThat(response.statusCode()).isEqualTo(200);
    var ids = new ArrayList<String>();
    for (JsonNode item : json.readTree(response.body()).path("items")) {
      ids.add(item.path("conversationId").asString() + ":" + item.path("seq").asLong());
    }
    return ids;
  }
}
