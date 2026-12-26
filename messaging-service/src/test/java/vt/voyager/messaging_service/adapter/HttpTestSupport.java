package vt.voyager.messaging_service.adapter;

import com.mongodb.client.ClientSession;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;
import java.util.Comparator;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.springframework.data.mongodb.core.MongoTemplate;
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
  @Autowired MongoTemplate mongo;
  @Autowired MongoClient mongoClient;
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

  MongoCollection<Document> collection(String name) {
    return mongo.getCollection(name);
  }

  static UUID uuid(String id) {
    return UUID.fromString(id);
  }

  static Bson ofConversation(String conversation) {
    return Filters.eq("conversationId", uuid(conversation));
  }

  List<Document> documents(String name, Bson filter) {
    return collection(name).find(filter).into(new ArrayList<>());
  }

  /** {@code null} khi không còn cuộc trò chuyện. */
  Document conversation(String id) {
    return collection("conversations").find(Filters.eq("_id", uuid(id))).first();
  }

  /** Thành viên trong database, theo thứ tự vào nhóm. */
  List<Document> members(String conversation) {
    var found = conversation(conversation);
    return found == null
        ? List.of()
        : found.getList("members", Document.class).stream()
            .sorted(
                Comparator.<Document>comparingLong(it -> number(it, "joinedSeq"))
                    .thenComparingLong(it -> number(it, "joinedPosition")))
            .toList();
  }

  /** Các tin trong database, theo seq. */
  List<Document> messages(String conversation) {
    return collection("messages")
        .find(ofConversation(conversation))
        .sort(new Document("seq", 1))
        .into(new ArrayList<>());
  }

  static long number(Document document, String field) {
    return ((Number) document.get(field)).longValue();
  }

  void updateConversation(String id, Bson update) {
    collection("conversations").updateOne(Filters.eq("_id", uuid(id)), update);
  }

  void updateMember(String conversation, UUID user, String field, Object value) {
    collection("conversations")
        .updateOne(
            Filters.and(
                Filters.eq("_id", uuid(conversation)), Filters.eq("members.userId", user)),
            Updates.set("members.$." + field, value));
  }

  /** Nội dung của một System line như service ghi. */
  static Document systemLine(String action, List<UUID> subjects) {
    return new Document("system", new Document("action", action).append("subjects", subjects));
  }

  static Document messageDocument(
      String conversation, long seq, UUID sender, String kind, Document content, Instant sentAt) {
    return new Document("conversationId", uuid(conversation))
        .append("seq", seq)
        .append("senderId", sender)
        .append("clientMessageId", UUID.randomUUID())
        .append("kind", kind)
        .append("content", content)
        .append("sentAt", Date.from(sentAt))
        .append("changedAt", Date.from(sentAt));
  }

  /** Chèn một dòng thẳng vào database, cho dữ liệu mà API không tạo được hoặc quá nhiều để gửi. */
  void insert(String conversation, long seq, Member sender, String kind, String text) {
    var content =
        "SYSTEM".equals(kind) ? systemLine("LEFT", List.of()) : new Document("text", text);
    collection("messages")
        .insertOne(
            messageDocument(conversation, seq, sender.id(), kind, content, Instant.now()));
    updateConversation(
        conversation,
        Updates.combine(
            Updates.max("lastSeq", seq), Updates.set("lastMessageAt", Date.from(Instant.now()))));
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

  /** Nhóm tạo thẳng trong database: API tạo nhóm thuộc story sau. */
  String group(List<Member> members) {
    var id = UUID.randomUUID();
    var now = Date.from(Instant.now());
    collection("conversations")
        .insertOne(
            new Document("_id", id)
                .append("kind", "GROUP")
                .append("name", "Nhóm")
                .append("version", 0L)
                .append("rev", 0L)
                .append("lastSeq", 0L)
                .append("createdAt", now)
                .append(
                    "members",
                    members.stream()
                        .map(
                            it ->
                                new Document("userId", it.id())
                                    .append("role", "MEMBER")
                                    .append("joinedSeq", 0L)
                                    .append("joinedPosition", 0)
                                    .append("joinedAt", now))
                        .toList()));
    for (var member : members) {
      collection("read_states")
          .insertOne(
              new Document("conversationId", id)
                  .append("userId", member.id())
                  .append("deliveredSeq", 0L)
                  .append("readSeq", 0L)
                  .append("muted", false));
    }
    return id.toString();
  }

  /** Mọi document của cả database thành chữ, để soi chữ đã phải biến mất. */
  String dump() {
    var text = new StringBuilder();
    for (var name : mongo.getCollectionNames()) {
      // toString của Document in UUID thành chữ; toJson thì mã hoá base64 nên không soi được.
      collection(name).find().forEach(it -> text.append(it.toString()));
    }
    return text.toString();
  }

  Document readState(UUID user, String conversation) {
    return collection("read_states")
        .find(Filters.and(ofConversation(conversation), Filters.eq("userId", user)))
        .first();
  }

  /** Con trỏ của một thành viên trong database: [deliveredSeq, readSeq]. */
  List<Long> pointers(Member member, String conversation) {
    var state = readState(member.id(), conversation);
    return List.of(number(state, "deliveredSeq"), number(state, "readSeq"));
  }

  static List<Long> seqs(JsonNode page) {
    var seqs = new ArrayList<Long>();
    page.path("items").forEach(it -> seqs.add(it.path("seq").asLong()));
    return seqs;
  }

  long count(String table, String conversation) {
    return switch (table) {
      case "conversation_members" -> members(conversation).size();
      case "message_attachments" ->
          collection("attachments").countDocuments(ofConversation(conversation));
      default -> collection(table).countDocuments(ofConversation(conversation));
    };
  }

  /** Một giao dịch chưa commit đang ghi vào vài document: ai ghi cùng chỗ phải chờ hoặc chạy lại. */
  final class Held implements AutoCloseable {
    final ClientSession session = mongoClient.startSession();

    Held() {
      session.startTransaction();
    }

    void update(String name, Bson filter, Bson update) {
      collection(name).updateOne(session, filter, update);
    }

    void delete(String name, Bson filter) {
      collection(name).deleteOne(session, filter);
    }

    void commit() {
      session.commitTransaction();
    }

    void rollback() {
      session.abortTransaction();
    }

    @Override
    public void close() {
      if (session.hasActiveTransaction()) {
        session.abortTransaction();
      }
      session.close();
    }
  }

  /** Như khoá một dòng: tăng {@code rev} của document trong một giao dịch chưa commit. */
  Held hold(String name, Object id) {
    var held = new Held();
    held.update(name, Filters.eq("_id", id), Updates.inc("rev", 1L));
    return held;
  }

  /**
   * Số lần đụng nhau server đã đếm. Lệnh trong giao dịch bị từ chối thì chỉ {@code totalAborted}
   * tăng, {@code writeConflicts} thì không.
   */
  long conflicts() {
    return conflicts(mongoClient);
  }

  /**
   * Giao dịch chỉ đọc cũng kết thúc bằng abort, nên trừ các abort do client gửi thành công: còn lại
   * là giao dịch server tự huỷ. Abort gửi cho giao dịch đã bị huỷ thì hỏng, không bị trừ.
   */
  static long conflicts(MongoClient client) {
    var status = client.getDatabase("admin").runCommand(new Document("serverStatus", 1));
    var metrics = status.get("metrics", Document.class);
    var sent =
        metrics.get("commands", Document.class).get("abortTransaction", Document.class);
    return number(metrics.get("operation", Document.class), "writeConflicts")
        + number(status.get("transactions", Document.class), "totalAborted")
        - (number(sent, "total") - number(sent, "failed"));
  }

  /**
   * Đã có người đụng vào chỗ đang bị giữ, kể từ lúc đọc {@code before}. Lệnh ghi ngoài giao dịch thì
   * server tự thử lại, chỉ thấy khi nó đang chạy.
   */
  boolean conflicted(long before) {
    return conflicts() > before
        || mongoClient
            .getDatabase("admin")
            .runCommand(new Document("currentOp", 1))
            .getList("inprog", Document.class)
            .stream()
            .anyMatch(
                it -> it.get("writeConflicts") instanceof Number count && count.longValue() > 0);
  }

  void awaitConflict(long before) {
    await(() -> conflicted(before));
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
