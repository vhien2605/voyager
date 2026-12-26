package vt.voyager.messaging_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import vt.voyager.messaging_service.domain.repository.MessageRepository;
import vt.voyager.messaging_service.application.port.outbound.MessageQueryPort;
import vt.voyager.messaging_service.domain.value.ConversationId;
import vt.voyager.messaging_service.domain.value.MessageId;
import vt.voyager.messaging_service.domain.value.MessageWindow;

/** TC-003: collection, unique index và nội dung tin linh hoạt. */
class CollectionSetupIntegrationTest {

  @Test
  void startingTwiceKeepsEveryUniqueIndex() {
    try (var first = MongoTestSupport.start("setup")) {
      // Lần khởi động thứ hai trên cùng database không lỗi.
    }
    try (var context = MongoTestSupport.start("setup")) {
      var mongo = context.getBean(MongoTemplate.class);
      var a = UUID.randomUUID();
      var b = UUID.randomUUID();

      refusesTwice(mongo, "conversations", new Document("directKey", "x:y"));
      refusesTwice(
          mongo,
          "conversations",
          new Document("createdBy", a).append("clientRequestId", b));
      refusesTwice(mongo, "read_states", new Document("conversationId", a).append("userId", b));
      refusesTwice(mongo, "messages", new Document("conversationId", a).append("seq", 1L));
      mongo.insert(sent(a, 2, b), "messages");
      assertThatThrownBy(() -> mongo.insert(sent(a, 3, b), "messages"))
          .isInstanceOf(DuplicateKeyException.class);
      for (var collection : List.of("attachments", "video_quotas", "outbox", "inbox")) {
        refusesTwice(mongo, collection, new Document("_id", UUID.randomUUID()));
      }
      refusesTwice(mongo, "removed_conversations", new Document("_id", UUID.randomUUID()));
      // Nhóm không có directKey, cuộc riêng không có clientRequestId: không coi là trùng nhau.
      mongo.insert(new Document("kind", "GROUP"), "conversations");
      mongo.insert(new Document("kind", "GROUP"), "conversations");
      assertThat(expiry(mongo, "inbox", "receivedAt_1")).isEqualTo(30 * 24 * 3600L);
      assertThat(expiry(mongo, "removed_conversations", "removedAt_1"))
          .isEqualTo(30 * 24 * 3600L);
    }
  }

  @Test
  void aMessageWithAnUnknownFieldAndOneWithoutNewFieldsStillRead() {
    try (var context = MongoTestSupport.start("flexible")) {
      var mongo = context.getBean(MongoTemplate.class);
      var talk = UUID.randomUUID();
      var sender = UUID.randomUUID();
      mongo.insert(
          sent(talk, 1, sender)
              .append("clientMessageId", UUID.randomUUID())
              .append("mood", "vui")
              .append("content", new Document("text", "chào").append("poll", new Document())),
          "messages");
      // Không có content.sharedPostId, replyToSeq, recalledAt, changedAt.
      mongo.insert(
          sent(talk, 2, sender)
              .append("clientMessageId", UUID.randomUUID())
              .append("content", new Document()),
          "messages");

      var id = new ConversationId(talk);
      var shown =
          context
              .getBean(MessageQueryPort.class)
              .find(id, MessageWindow.of(null, null, null, 50));
      assertThat(shown).extracting(it -> it.text()).containsExactly("chào", "");
      var stored = context.getBean(MessageRepository.class).find(new MessageId(id, 2)).orElseThrow();
      assertThat(stored.recalled()).isFalse();
      assertThat(stored.replyTo()).isNull();
      assertThat(stored.sharedPostId()).isNull();
    }
  }

  private static Document sent(UUID conversation, long seq, UUID sender) {
    return new Document("conversationId", conversation)
        .append("seq", seq)
        .append("senderId", sender)
        .append("clientMessageId", sender)
        .append("kind", "TEXT")
        .append("sentAt", new Date());
  }

  private static void refusesTwice(MongoTemplate mongo, String collection, Document document) {
    mongo.insert(new Document(document), collection);
    assertThatThrownBy(() -> mongo.insert(new Document(document), collection))
        .as(collection + " " + document.keySet())
        .isInstanceOf(DuplicateKeyException.class);
  }

  private static long expiry(MongoTemplate mongo, String collection, String index) {
    for (var it : mongo.getCollection(collection).listIndexes()) {
      if (it.getString("name").equals(index)) {
        return ((Number) it.get("expireAfterSeconds")).longValue();
      }
    }
    throw new AssertionError("Không có chỉ mục " + index);
  }
}
