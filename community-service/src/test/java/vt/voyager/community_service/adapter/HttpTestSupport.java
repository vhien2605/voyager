package vt.voyager.community_service.adapter;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Gọi API thật qua HTTP; khoá ký token, đồng hồ và các bước hay dùng của một cuộc trò chuyện. */
abstract class HttpTestSupport {
  static final String ISSUER = "http://localhost:8180/realms/voyager";
  static final RSAKey KEY = key();
  static final RSAKey OTHER_KEY = key();
  static final String BASE = "/api/conversations";
  static final String LINK_SECRET = "khoa-ky-link-chi-dung-trong-test-0123456789";

  /** Giờ của service: chạy như thật, test chỉnh tiến lùi được. */
  static final MutableClock CLOCK = new MutableClock();

  @TestConfiguration
  static class TestKeys {
    @Bean
    @Primary
    Clock testClock() {
      return CLOCK;
    }

    @Bean
    @Primary
    JwtDecoder testJwtDecoder() throws JOSEException {
      NimbusJwtDecoder decoder =
          NimbusJwtDecoder.withPublicKey((RSAPublicKey) KEY.toPublicKey()).build();
      decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));
      return decoder;
    }
  }

  @LocalServerPort int port;
  // Mapper riêng: mapper của service giới hạn thân request 64 KB, câu trả lời dài hơn thế.
  final JsonMapper json = JsonMapper.builder().build();
  @Autowired JdbcTemplate jdbc;
  final HttpClient http = HttpClient.newHttpClient();

  HttpResponse<String> call(String method, String path, String token) {
    return send(method, path, token, null);
  }

  HttpResponse<String> send(String method, String path, String token, String body) {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .timeout(Duration.ofSeconds(30))
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body));
    if (body != null) {
      request.header("Content-Type", "application/json");
    }
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
    try {
      return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    } catch (IOException | InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  record Member(UUID id, String token) {}

  static Member member() {
    var id = UUID.randomUUID();
    return new Member(id, token(id, KEY, List.of("USER"), 3600));
  }

  JsonNode body(HttpResponse<String> response) {
    return json.readTree(response.body());
  }

  String code(HttpResponse<String> response) {
    return body(response).path("code").asString("");
  }

  HttpResponse<String> open(Member me, UUID other) {
    return send("POST", BASE + "/direct", me.token(), "{\"userId\":\"" + other + "\"}");
  }

  HttpResponse<String> post(Member me, String conversation, UUID clientId, String text) {
    return send(
        "POST",
        BASE + "/" + conversation + "/messages",
        me.token(),
        json.writeValueAsString(Map.of("clientMessageId", clientId, "text", text)));
  }

  HttpResponse<String> post(Member me, String conversation, String text) {
    return post(me, conversation, UUID.randomUUID(), text);
  }

  /** Gửi kèm replyToSeq; giá trị được đưa thẳng vào JSON để thử cả chữ, số lẻ và null. */
  HttpResponse<String> reply(
      Member me, String conversation, UUID clientId, String text, String replyToSeq) {
    return send(
        "POST",
        BASE + "/" + conversation + "/messages",
        me.token(),
        "{\"clientMessageId\":\"%s\",\"text\":%s,\"replyToSeq\":%s}"
            .formatted(clientId, json.writeValueAsString(text), replyToSeq));
  }

  HttpResponse<String> reply(Member me, String conversation, String text, long replyToSeq) {
    return reply(me, conversation, UUID.randomUUID(), text, String.valueOf(replyToSeq));
  }

  HttpResponse<String> recall(Member me, String conversation, long seq) {
    return call("DELETE", BASE + "/" + conversation + "/messages/" + seq, me.token());
  }

  HttpResponse<String> message(Member me, String conversation, long seq) {
    return call("GET", BASE + "/" + conversation + "/messages/" + seq, me.token());
  }

  /** Chèn một dòng bằng SQL, cho dữ liệu mà API không tạo được hoặc quá nhiều để gửi từng tin. */
  void insert(String conversation, long seq, Member sender, String kind, String text) {
    jdbc.update(
        "insert into messages"
            + " (conversation_id, seq, sender_id, client_message_id, kind, body, sent_at, action)"
            + " values (?::uuid, ?, ?, gen_random_uuid(), ?, ?, now(), ?)",
        conversation,
        seq,
        sender.id(),
        kind,
        text,
        // Dòng hệ thống nào cũng phải có action.
        "SYSTEM".equals(kind) ? "LEFT" : null);
    jdbc.update(
        "update conversations set last_seq = greatest(last_seq, ?), last_message_at = now()"
            + " where id = ?::uuid",
        seq,
        conversation);
  }

  HttpResponse<String> view(Member me, String conversation) {
    return call("GET", BASE + "/" + conversation, me.token());
  }

  HttpResponse<String> read(Member me, String conversation, String query) {
    return call("GET", BASE + "/" + conversation + "/messages" + query, me.token());
  }

  HttpResponse<String> list(Member me, String query) {
    return call("GET", BASE + query, me.token());
  }

  HttpResponse<String> markRead(Member me, String conversation, long seq) {
    return send("PUT", BASE + "/" + conversation + "/read", me.token(), "{\"seq\":" + seq + "}");
  }

  HttpResponse<String> mute(Member me, String conversation, boolean muted) {
    return send(
        "PUT", BASE + "/" + conversation + "/mute", me.token(), "{\"muted\":" + muted + "}");
  }

  int unread(Member me) {
    var response = call("GET", BASE + "/unread-count", me.token());
    if (response.statusCode() != 200) {
      throw new AssertionError("unread-count trả " + response.statusCode());
    }
    return body(response).path("count").asInt(-1);
  }

  /** Nhóm tạo thẳng bằng SQL: API tạo nhóm thuộc story sau. */
  String group(List<Member> members) {
    var id = UUID.randomUUID().toString();
    jdbc.update(
        "insert into conversations (id, kind, name, created_at)"
            + " values (?::uuid, 'GROUP', 'Nhóm', now())",
        id);
    for (var member : members) {
      jdbc.update(
          "insert into conversation_members (conversation_id, user_id, role, joined_at)"
              + " values (?::uuid, ?, 'MEMBER', now())",
          id,
          member.id());
    }
    return id;
  }

  /** Con trỏ của một thành viên trong database: [deliveredSeq, readSeq]. */
  List<Long> pointers(Member member, String conversation) {
    return jdbc.queryForObject(
        "select delivered_seq, read_seq from conversation_members"
            + " where conversation_id = ?::uuid and user_id = ?",
        (rs, row) -> List.of(rs.getLong(1), rs.getLong(2)),
        conversation,
        member.id());
  }

  static List<Long> seqs(JsonNode page) {
    var seqs = new ArrayList<Long>();
    page.path("items").forEach(it -> seqs.add(it.path("seq").asLong()));
    return seqs;
  }

  long count(String table, String conversation) {
    return jdbc.queryForObject(
        "select count(*) from " + table + " where conversation_id = ?::uuid",
        Long.class,
        conversation);
  }

  static void await(BooleanSupplier condition) {
    await(Duration.ofSeconds(10), condition);
  }

  static void await(Duration limit, BooleanSupplier condition) {
    long deadline = System.nanoTime() + limit.toNanos();
    while (!condition.getAsBoolean()) {
      if (System.nanoTime() > deadline) {
        throw new AssertionError("Quá " + limit + " vẫn chưa đạt");
      }
      pause(50);
    }
  }

  static void pause(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  static Duration since(long nanos) {
    return Duration.ofNanos(System.nanoTime() - nanos);
  }

  static String token(UUID user, RSAKey key, List<String> roles, int ttlSeconds) {
    return token(user, user + "@example.test", key, roles, ttlSeconds);
  }

  static String token(UUID user, String email, RSAKey key, List<String> roles, int ttlSeconds) {
    return sign(key, claims(user, email, roles, ttlSeconds).build());
  }

  /** Token của một phiên đăng nhập cụ thể (claim sid). */
  static String sessionToken(UUID user, String sessionId) {
    return sign(
        KEY,
        claims(user, user + "@example.test", List.of("USER"), 300).claim("sid", sessionId).build());
  }

  /** Token client credentials: không có role User, chỉ có scope. */
  static String serviceToken(String scope) {
    return sign(
        KEY,
        claims(UUID.randomUUID(), "svc@example.test", List.of(), 300)
            .claim("scope", scope)
            .build());
  }

  private static JWTClaimsSet.Builder claims(
      UUID user, String email, List<String> roles, int ttlSeconds) {
    Instant now = Instant.now();
    return new JWTClaimsSet.Builder()
        .issuer(ISSUER)
        .subject(user.toString())
        .claim("email", email)
        .claim("name", "Nguyen An")
        .claim("realm_access", Map.of("roles", roles))
        .issueTime(Date.from(now.minusSeconds(60)))
        .expirationTime(Date.from(now.plusSeconds(ttlSeconds)));
  }

  private static String sign(RSAKey key, JWTClaimsSet claims) {
    var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
    try {
      jwt.sign(new RSASSASigner(key));
    } catch (JOSEException e) {
      throw new IllegalStateException(e);
    }
    return jwt.serialize();
  }

  private static RSAKey key() {
    try {
      return new RSAKeyGenerator(2048).generate();
    } catch (JOSEException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Chạy mọi việc cùng một thời điểm, trả kết quả theo thứ tự. */
  static <T> List<T> together(List<Callable<T>> tasks) throws Exception {
    var barrier = new CyclicBarrier(tasks.size());
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      var running = new ArrayList<Future<T>>();
      for (var task : tasks) {
        running.add(
            pool.submit(
                () -> {
                  barrier.await();
                  return task.call();
                }));
      }
      var results = new ArrayList<T>();
      for (var future : running) {
        results.add(future.get());
      }
      return results;
    }
  }
}
