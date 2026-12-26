package vt.voyager.messaging_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static vt.voyager.messaging_service.adapter.MongoFixture.people;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitOperations;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.messaging_service.adapter.outbound.messaging.RabbitOutboxRelay;
import vt.voyager.messaging_service.adapter.outbound.messaging.ReceiptSignalAdapter;
import vt.voyager.messaging_service.application.dto.FeedCursor;
import vt.voyager.messaging_service.application.port.outbound.AttachmentQueryPort;
import vt.voyager.messaging_service.application.port.outbound.ConversationQueryPort;
import vt.voyager.messaging_service.application.port.outbound.MessageFeedQueryPort;
import vt.voyager.messaging_service.application.port.outbound.MessageQueryPort;
import vt.voyager.messaging_service.application.port.outbound.SearchQueryPort;
import vt.voyager.messaging_service.domain.value.ConversationId;
import vt.voyager.messaging_service.domain.value.GalleryCursor;
import vt.voyager.messaging_service.domain.value.GalleryWindow;
import vt.voyager.messaging_service.domain.value.MessageId;
import vt.voyager.messaging_service.domain.value.MessageWindow;
import vt.voyager.messaging_service.domain.value.PageCursor;
import vt.voyager.messaging_service.domain.value.SearchCursor;
import vt.voyager.messaging_service.domain.value.UserId;

/** Các câu đọc và hai đường phát event trên MongoDB thật. */
class StorageReadIntegrationTest {

  @Test
  void whatTheScreensAndTheIndexRead() {
    try (var context = MongoTestSupport.start("reads")) {
      var it = new MongoFixture(context);
      var turns = MongoFixture.turns(context);
      var people = people(4);
      var me = people.get(0);
      var peer = people.get(1);
      var start = Instant.now().minusSeconds(1);
      var direct = it.direct(turns, me, peer);
      var empty = it.direct(turns, me, people.get(2));
      var group = it.group(turns, people);
      var file = it.upload(turns, me, direct, "IMAGE", 2);
      it.send(turns, me, direct, UUID.randomUUID(), "", null, file);
      var asset = UUID.randomUUID();
      turns.run(() -> it.attachments.ready(UUID.randomUUID(), file.get(1), asset, 3, 4, null));
      var longText = "😀".repeat(250);
      it.send(turns, peer, direct, UUID.randomUUID(), longText, 1L, List.of());
      it.send(turns, peer, direct, UUID.randomUUID(), "trả lời", 2L, List.of());

      var list = context.getBean(ConversationQueryPort.class);
      var shown = context.getBean(MessageQueryPort.class);
      var mine = new UserId(me);
      var talk = new ConversationId(direct);

      var summaries = list.summaries(mine, null, 10);
      assertThat(summaries).extracting(s -> s.id()).containsExactly(direct, group);
      assertThat(list.summaries(mine, List.of(empty))).isEmpty();
      var first = summaries.getFirst();
      assertThat(first.peer()).isEqualTo(new UserId(peer));
      assertThat(first.lastMessage().text()).isEqualTo("trả lời");
      assertThat(first.readSeq()).isEqualTo(1);
      assertThat(first.faces()).isEmpty();
      assertThat(summaries.getLast().faces()).hasSize(2).doesNotContain(mine);
      assertThat(summaries.getLast().lastMessage().system().userIds()).hasSize(3);
      assertThat(list.summaries(mine, first.cursor(), 10))
          .extracting(s -> s.id())
          .containsExactly(group);
      assertThat(list.unreadCount(mine)).isEqualTo(1);
      assertThat(list.unreadCount(new UserId(peer))).isEqualTo(1);

      var page = shown.find(talk, MessageWindow.of(null, null, null, 2));
      assertThat(page).extracting(m -> m.seq()).containsExactly(2L, 3L);
      assertThat(page.getFirst().replyTo().attachment().name()).isEqualTo("IMAGE");
      assertThat(page.getLast().replyTo().text()).isEqualTo("😀".repeat(100));
      var pictures = shown.find(new MessageId(talk, 1)).orElseThrow().attachments();
      assertThat(pictures).extracting(a -> a.id()).containsExactlyElementsOf(file);
      assertThat(shown.find(talk, MessageWindow.of(null, 1L, null, 1)))
          .extracting(m -> m.seq())
          .containsExactly(2L);

      var gallery = context.getBean(AttachmentQueryPort.class);
      assertThat(gallery.gallery(talk, GalleryWindow.of(null, 30), 31))
          .singleElement()
          .satisfies(g -> assertThat(g.attachment().assetId()).isEqualTo(asset));
      assertThat(gallery.gallery(talk, GalleryWindow.of(new GalleryCursor(1, 2), 30), 31))
          .isEmpty();

      var search = context.getBean(SearchQueryPort.class);
      assertThat(search.titles(mine)).extracting(t -> t.id()).containsExactly(direct, group);
      var found =
          List.of(
              new SearchCursor(Instant.now(), direct, 3),
              new SearchCursor(Instant.now(), group, 1),
              new SearchCursor(Instant.now(), direct, 2));
      assertThat(search.messages(found)).extracting(h -> h.seq()).containsExactly(3L, 2L);

      it.conversations.markRead(me, direct, 99);
      var state = it.find("read_states", "userId", me);
      assertThat(state)
          .filteredOn(s -> s.get("conversationId").equals(direct))
          .singleElement()
          .satisfies(
              s -> {
                assertThat(s.get("readSeq")).isEqualTo(3L);
                assertThat(s.get("deliveredSeq")).isEqualTo(3L);
              });
      turns.run(() -> it.conversations.mute(me, direct, true));
      assertThat(list.summaries(mine, List.of(direct)).getFirst().muted()).isTrue();

      var feed = context.getBean(MessageFeedQueryPort.class);
      turns.run(direct, () -> it.messages.recall(peer, direct, 3));
      var all = feed.changedAfter(new FeedCursor(start, null), 100);
      assertThat(all.getLast().seq()).isEqualTo(3);
      assertThat(all.getLast().text()).isNull();
      var half = feed.changedAfter(new FeedCursor(start, null), 2);
      assertThat(feed.changedAfter(half.getLast().cursor(), 100))
          .containsExactlyElementsOf(all.subList(2, all.size()));
      assertThat(feed.find(List.of(new MessageId(talk, 2), new MessageId(talk, 77))))
          .singleElement()
          .satisfies(m -> assertThat(m.text()).isEqualTo(longText));

      // Người cuối rời: nhóm bị xoá thật và được nhớ cho Search index.
      for (var member : people) {
        turns.run(group, () -> it.groups.remove(member, group, member));
      }
      assertThat(it.one("conversations", group)).isNull();
      assertThat(it.find("read_states", "conversationId", group)).isEmpty();
      assertThat(it.seqs(group)).isEmpty();
      assertThat(feed.removedSince(start)).containsExactly(group);
      assertThat(it.events("search.conversation.removed", group.toString())).isEqualTo(1);
    }
  }

  @Test
  void theOutboxAndTheReceiptRoundReachTheExchange() {
    try (var context = MongoTestSupport.start("relay")) {
      var it = new MongoFixture(context);
      var turns = MongoFixture.turns(context);
      var people = people(2);
      var talk = it.direct(turns, people.get(0), people.get(1));
      it.send(turns, people.get(0), talk, "không đi qua hàng đợi");

      var channel = mock(RabbitOperations.class);
      var rabbit = mock(RabbitTemplate.class);
      when(rabbit.invoke(any()))
          .then(
              call ->
                  call.<RabbitOperations.OperationsCallback<?>>getArgument(0)
                      .doInRabbit(channel));
      var relay = new RabbitOutboxRelay(it.mongo, rabbit);
      ReflectionTestUtils.invokeMethod(relay, "relay");

      var sent = ArgumentCaptor.forClass(Message.class);
      verify(channel)
          .send(eq("voyager.messaging"), eq("chat.message.created"), sent.capture());
      verify(channel).waitForConfirmsOrDie(anyLong());
      assertThat(new String(sent.getValue().getBody(), StandardCharsets.UTF_8))
          .contains("\"source\":\"messaging-service\"", talk.toString())
          .doesNotContain("không đi qua hàng đợi");
      assertEnvelope(sent.getValue(), "chat.message.created");
      assertThat(it.mongo.findAll(org.bson.Document.class, "outbox")).isEmpty();

      var receipts =
          new ReceiptSignalAdapter(
              it.mongo, rabbit, JsonMapper.builder().build(), Clock.systemUTC());
      receipts.changed(talk, new UserId(people.get(0)));
      receipts.publish();

      var signal = ArgumentCaptor.forClass(Message.class);
      verify(rabbit)
          .send(eq("voyager.messaging"), eq("chat.receipts.changed"), signal.capture());
      assertThat(new String(signal.getValue().getBody(), StandardCharsets.UTF_8))
          .contains("\"readSeq\":1", people.get(0).toString(), people.get(1).toString());
      assertEnvelope(signal.getValue(), "chat.receipts.changed");
    }
  }

  private static void assertEnvelope(Message event, String type) {
    var json = JsonMapper.builder().build().readTree(event.getBody());
    assertThat(UUID.fromString(json.path("eventId").asString())).isNotNull();
    assertThat(json.path("type").asString()).isEqualTo(type);
    assertThat(json.path("source").asString()).isEqualTo("messaging-service");
    assertThat(json.path("payload").path("conversationId").asString()).isNotBlank();
  }
}
