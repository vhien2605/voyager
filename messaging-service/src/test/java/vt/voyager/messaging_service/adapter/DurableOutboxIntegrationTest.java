package vt.voyager.messaging_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mongodb.ConnectionString;
import com.mongodb.MongoClientSettings;
import com.mongodb.client.MongoClients;
import com.mongodb.event.CommandListener;
import com.mongodb.event.CommandStartedEvent;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.bson.BsonDocument;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.messaging_service.adapter.outbound.messaging.OutboxEventPublisherAdapter;
import vt.voyager.messaging_service.adapter.outbound.messaging.RabbitOutboxRelay;
import vt.voyager.messaging_service.domain.event.ConversationRemoved;

/** Relay chỉ phát event đã bền, mà lượt đánh thức ngay sau commit vẫn thấy event. */
class DurableOutboxIntegrationTest {

  @Test
  void theOutboxIsReadWithMajorityReadConcern() {
    var reads = new ArrayList<BsonDocument>();
    var listener =
        new CommandListener() {
          @Override
          public void commandStarted(CommandStartedEvent event) {
            if (event.getCommandName().equals("find")) {
              // Driver dùng lại vùng nhớ của lệnh sau khi gọi xong.
              reads.add(event.getCommand().clone());
            }
          }
        };
    var settings =
        MongoClientSettings.builder()
            .applyConnectionString(new ConnectionString(MongoTestSupport.MONGO.getReplicaSetUrl()))
            .addCommandListener(listener)
            .build();
    try (var client = MongoClients.create(settings)) {
      var relay =
          new RabbitOutboxRelay(new MongoTemplate(client, "outbox-read"), mock(RabbitTemplate.class));
      ReflectionTestUtils.invokeMethod(relay, "relay");
    }

    assertThat(reads)
        .singleElement()
        .satisfies(
            find -> {
              assertThat(find.getString("find").getValue()).isEqualTo("outbox");
              assertThat(find.getDocument("readConcern").getString("level").getValue())
                  .isEqualTo("majority");
            });
  }

  /** Không có vòng quét ở đây: chỉ lượt đánh thức sau commit phát được event. */
  @Test
  void theWakeUpAfterACommitAlreadySeesTheEvent() {
    try (var context = MongoTestSupport.start("outbox-wake")) {
      var mongo = context.getBean(MongoTemplate.class);
      var rabbit = mock(RabbitTemplate.class);
      when(rabbit.invoke(any())).thenReturn(null);
      var relay = new RabbitOutboxRelay(mongo, rabbit);
      var events =
          new OutboxEventPublisherAdapter(
              mongo, JsonMapper.builder().build(), Clock.systemUTC(), relay);
      var transaction = context.getBean(TransactionTemplate.class);

      List<Integer> missed = new ArrayList<>();
      for (int i = 0; i < 200; i++) {
        transaction.executeWithoutResult(
            status ->
                events.publish(new ConversationRemoved(UUID.randomUUID())));
        try {
          HttpTestSupport.await(
              Duration.ofSeconds(1), () -> mongo.findAll(org.bson.Document.class, "outbox").isEmpty());
        } catch (AssertionError e) {
          missed.add(i);
        }
      }
      ReflectionTestUtils.invokeMethod(relay, "stop");

      assertThat(missed).isEmpty();
    }
  }
}
