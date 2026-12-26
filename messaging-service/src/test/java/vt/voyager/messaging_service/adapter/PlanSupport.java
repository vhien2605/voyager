package vt.voyager.messaging_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.mongodb.client.model.CreateCollectionOptions;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.MongoTemplate;

/**
 * Nạp dữ liệu và xem kế hoạch của đúng các lệnh mà repository chạy, ghi bằng profiler của MongoDB.
 */
final class PlanSupport {
  private PlanSupport() {}

  static UUID id(String prefix, int n) {
    return UUID.nameUUIDFromBytes((prefix + n).getBytes());
  }

  /**
   * {@code conversations} nhóm, mỗi nhóm {@code messages} tin và 5 người; {@code user} là Group admin
   * của {@code mine} nhóm đầu. 2.000 nhóm đầu có 5 tin, mỗi tin 10 ảnh.
   */
  static void load(MongoTemplate mongo, UUID user, int conversations, int messages, int mine) {
    var now = Instant.now();
    var batch = new Batch(mongo);
    for (int c = 1; c <= conversations; c++) {
      var id = id("c", c);
      var members = new ArrayList<Document>();
      for (int p = 1; p <= 5; p++) {
        var member = p == 1 && c <= mine ? user : UUID.randomUUID();
        members.add(
            new Document("userId", member)
                .append("role", p == 1 ? "ADMIN" : "MEMBER")
                .append("joinedSeq", 1L)
                .append("joinedPosition", p)
                .append("joinedAt", Date.from(now)));
        batch.add(
            "read_states",
            new Document("conversationId", id)
                .append("userId", member)
                .append("deliveredSeq", 1L)
                .append("readSeq", 1L)
                .append("muted", false));
      }
      batch.add(
          "conversations",
          new Document("_id", id)
              .append("kind", "GROUP")
              .append("name", "n")
              .append("version", 0L)
              .append("rev", 0L)
              .append("lastSeq", (long) messages)
              .append("lastMessageAt", Date.from(now.minusSeconds(60L * c)))
              .append("createdBy", id("u", c))
              .append("clientRequestId", id("r", c))
              .append("members", members));
      for (int s = 1; s <= messages; s++) {
        batch.add(
            "messages",
            new Document("_id", new ObjectId())
                .append("conversationId", id)
                .append("seq", (long) s)
                .append("senderId", user)
                .append("clientMessageId", UUID.randomUUID())
                .append("kind", "TEXT")
                .append("content", new Document("text", "tin"))
                .append("sentAt", Date.from(now.minusSeconds(messages - s)))
                .append("changedAt", Date.from(now.minusSeconds(messages - s))));
      }
      for (int s = 1; c <= 2000 && s <= 5; s++) {
        for (int p = 1; p <= 10; p++) {
          batch.add(
              "attachments",
              file(id, "READY", now)
                  .append("seq", (long) s * (messages / 5))
                  .append("position", p)
                  .append("assetId", UUID.randomUUID()));
        }
      }
      if (c <= 200) {
        batch.add("attachments", file(id, "UPLOADING", now));
        batch.add("attachments", file(id, "PROCESSING", now).append("processingStartedAt", new Date()));
      }
    }
    batch.flush();
  }

  private static Document file(UUID conversation, String status, Instant now) {
    return new Document("_id", UUID.randomUUID())
        .append("conversationId", conversation)
        .append("ownerId", UUID.randomUUID())
        .append("kind", "IMAGE")
        .append("objectKey", "k")
        .append("status", status)
        .append("requestedAt", Date.from(now))
        .append("rev", 0L);
  }

  /** Chạy {@code work} với profiler bật, in kế hoạch, và đòi mọi lệnh đi bằng chỉ mục. */
  static void assertIndexed(MongoTemplate mongo, Runnable work) {
    var db = mongo.getDb();
    db.createCollection(
        "system.profile", new CreateCollectionOptions().capped(true).sizeInBytes(32 << 20));
    mongo.executeCommand("{profile: 2}");
    work.run();
    mongo.executeCommand("{profile: 0}");
    List<Document> ops = new ArrayList<>();
    db.getCollection("system.profile").find().into(ops);
    var planned = ops.stream().filter(it -> it.containsKey("planSummary")).toList();
    for (var it : planned) {
      System.out.printf(
          "%s %s | %s | xem %s, trả %s%s%n",
          it.getString("op"),
          it.getString("ns"),
          it.getString("planSummary"),
          it.get("docsExamined"),
          it.get("nreturned"),
          it.getBoolean("hasSortStage", false) ? " | SORT" : "");
    }
    assertThat(planned).isNotEmpty();
    assertThat(planned)
        .allSatisfy(
            it -> {
              assertThat(it.getString("planSummary")).doesNotContain("COLLSCAN");
              assertThat(it.getBoolean("hasSortStage", false)).isFalse();
              // Không lệnh nào xem cả bảng hay cả một cuộc trò chuyện dài để trả một trang.
              var examined = (Number) it.get("docsExamined");
              assertThat(examined == null ? 0 : examined.longValue()).isLessThan(1_000);
            });
  }

  private static final class Batch {
    private final MongoTemplate mongo;
    private final java.util.Map<String, List<Document>> pending = new java.util.HashMap<>();

    Batch(MongoTemplate mongo) {
      this.mongo = mongo;
    }

    void add(String collection, Document document) {
      var list = pending.computeIfAbsent(collection, it -> new ArrayList<>());
      list.add(document);
      if (list.size() == 10_000) {
        mongo.getCollection(collection).insertMany(list);
        list.clear();
      }
    }

    void flush() {
      pending.forEach(
          (collection, list) -> {
            if (!list.isEmpty()) {
              mongo.getCollection(collection).insertMany(list);
            }
          });
    }
  }
}
