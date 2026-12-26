package vt.voyager.messaging_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static vt.voyager.messaging_service.adapter.MongoFixture.people;

import com.mongodb.MongoException;
import com.mongodb.client.MongoClient;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Sorts;
import java.util.ArrayList;
import java.util.List;
import org.bson.BsonTimestamp;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.messaging_service.application.port.outbound.ConversationQueryPort;
import vt.voyager.messaging_service.application.port.outbound.MessageQueryPort;
import vt.voyager.messaging_service.domain.repository.ConversationRepository;
import vt.voyager.messaging_service.domain.value.ConversationId;
import vt.voyager.messaging_service.domain.value.MessageWindow;
import vt.voyager.messaging_service.domain.value.UserId;

/** Giao dịch chỉ đọc không được để MongoDB phải ghi gì. */
class ReadOnlyTransactionIntegrationTest {

  @Test
  void readingWritesNothingToTheOplog() {
    try (var context = MongoTestSupport.start("read-only")) {
      var it = new MongoFixture(context);
      var turns = MongoFixture.turns(context);
      var people = people(2);
      var me = new UserId(people.get(0));
      var talk = it.direct(turns, people.get(0), people.get(1));
      it.send(turns, people.get(1), talk, "chào");

      var client = context.getBean(MongoClient.class);
      var talks = context.getBean(ConversationRepository.class);
      var list = context.getBean(ConversationQueryPort.class);
      var shown = context.getBean(MessageQueryPort.class);
      var id = new ConversationId(talk);
      var before = lastOperation(client);

      assertThat(talks.find(id).orElseThrow().lastSeq()).isEqualTo(1);
      assertThat(shown.find(id, MessageWindow.of(null, null, null, 10)))
          .singleElement()
          .satisfies(m -> assertThat(m.text()).isEqualTo("chào"));
      assertThat(list.summaries(me, null, 10)).extracting(s -> s.id()).containsExactly(talk);
      assertThat(list.unreadCount(me)).isEqualTo(1);

      assertThat(commitsWithoutWrites(client, before)).isEmpty();
    }
  }

  @Test
  void findInsideAWritingTransactionKeepsTheWrite() {
    try (var context = MongoTestSupport.start("read-joined")) {
      var it = new MongoFixture(context);
      var people = people(2);
      var talk = it.direct(MongoFixture.turns(context), people.get(0), people.get(1));
      var talks = context.getBean(ConversationRepository.class);
      var byId = new Query(Criteria.where("_id").is(talk));

      context
          .getBean(TransactionTemplate.class)
          .executeWithoutResult(
              status -> {
                it.mongo.updateFirst(byId, new Update().set("name", "đã ghi"), "conversations");
                // Đọc trong cùng giao dịch: thấy lệnh ghi chưa commit.
                assertThat(talks.find(new ConversationId(talk)).orElseThrow().name())
                    .isEqualTo("đã ghi");
              });

      assertThat(it.one("conversations", talk).getString("name")).isEqualTo("đã ghi");
    }
  }

  /** Cách các test tranh chấp đếm lần đụng: huỷ một giao dịch đọc không được tính. */
  @Test
  void onlyARealCollisionCountsAsAConflict() {
    try (var context = MongoTestSupport.start("conflict-count")) {
      var it = new MongoFixture(context);
      var people = people(2);
      var talk = it.direct(MongoFixture.turns(context), people.get(0), people.get(1));
      var client = context.getBean(MongoClient.class);
      var rows = client.getDatabase("conflict-count").getCollection("conversations");
      var row = Filters.eq("_id", talk);
      var write = new Document("$inc", new Document("rev", 1));
      long before = HttpTestSupport.conflicts(client);

      context.getBean(ConversationRepository.class).find(new ConversationId(talk));
      assertThat(HttpTestSupport.conflicts(client)).isEqualTo(before);

      try (var first = client.startSession();
          var second = client.startSession()) {
        first.startTransaction();
        second.startTransaction();
        rows.updateOne(first, row, write);
        try {
          rows.updateOne(second, row, write);
        } catch (MongoException expected) {
          // Bên đến sau bị từ chối.
        }
        // Driver vẫn gửi abort cho giao dịch server đã huỷ; lệnh đó hỏng và không được trừ đi.
        second.abortTransaction();
        first.abortTransaction();
      }
      assertThat(HttpTestSupport.conflicts(client)).isEqualTo(before + 1);
    }
  }

  private static BsonTimestamp lastOperation(MongoClient client) {
    return client
        .getDatabase("local")
        .getCollection("oplog.rs")
        .find()
        .sort(Sorts.descending("$natural"))
        .first()
        .get("ts", BsonTimestamp.class);
  }

  /** Dòng MongoDB ghi khi commit một giao dịch không ghi gì. */
  private static List<Document> commitsWithoutWrites(MongoClient client, BsonTimestamp after) {
    return client
        .getDatabase("local")
        .getCollection("oplog.rs")
        .find(
            Filters.and(
                Filters.gt("ts", after),
                Filters.eq("op", "n"),
                Filters.regex("o.msg", "^read-only transaction")))
        .into(new ArrayList<>());
  }
}
