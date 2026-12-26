package vt.voyager.messaging_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.messaging_service.application.dto.FeedCursor;
import vt.voyager.messaging_service.application.port.outbound.ConversationQueryPort;
import vt.voyager.messaging_service.application.port.outbound.MessageFeedQueryPort;
import vt.voyager.messaging_service.application.port.outbound.MessageQueryPort;
import vt.voyager.messaging_service.application.port.outbound.SearchQueryPort;
import vt.voyager.messaging_service.domain.repository.AttachmentRepository;
import vt.voyager.messaging_service.domain.repository.ConversationRepository;
import vt.voyager.messaging_service.domain.repository.MessageRepository;
import vt.voyager.messaging_service.domain.repository.VideoQuotaRepository;
import vt.voyager.messaging_service.domain.value.ConversationId;
import vt.voyager.messaging_service.domain.value.MessageId;
import vt.voyager.messaging_service.domain.value.MessageWindow;
import vt.voyager.messaging_service.domain.value.PageCursor;
import vt.voyager.messaging_service.domain.value.SearchCursor;
import vt.voyager.messaging_service.domain.value.UserId;

/**
 * Kế hoạch của danh sách, trang tin và các lệnh nhóm trên 20.000 nhóm, 1 triệu tin. Chỉ chạy khi gọi
 * {@code -Dexplain=true}.
 */
@EnabledIfSystemProperty(named = "explain", matches = "true")
class GroupQueryPlanTest {

  @Test
  void noGroupQueryScansAWholeTable() {
    try (var context = MongoTestSupport.start("group_plans")) {
      var mongo = context.getBean(MongoTemplate.class);
      var user = UUID.randomUUID();
      PlanSupport.load(mongo, user, 20_000, 50, 20);
      var messages = context.getBean(MessageRepository.class);
      var shown = context.getBean(MessageQueryPort.class);
      var list = context.getBean(ConversationQueryPort.class);
      var files = context.getBean(AttachmentRepository.class);
      var conversations = context.getBean(ConversationRepository.class);
      var videos = context.getBean(VideoQuotaRepository.class);
      var search = context.getBean(SearchQueryPort.class);
      var feed = context.getBean(MessageFeedQueryPort.class);
      var transaction = context.getBean(TransactionTemplate.class);
      var talk = PlanSupport.id("c", 7);
      var group = new ConversationId(talk);
      var me = new UserId(user);
      var other = new UserId(UUID.randomUUID());

      PlanSupport.assertIndexed(
          mongo,
          () -> {
            assertThat(list.summaries(me, null, 21)).hasSize(20);
            assertThat(list.summaries(me, new PageCursor(Instant.now(), talk), 21)).hasSize(20);
            assertThat(list.summaries(me, List.of(talk))).hasSize(1);
            list.unreadCount(me);
            assertThat(search.titles(me)).hasSize(20);
            assertThat(search.messages(List.of(new SearchCursor(Instant.now(), talk, 5))))
                .hasSize(1);
            assertThat(shown.find(group, MessageWindow.of(null, null, null, 50))).hasSize(50);
            assertThat(conversations.find(group)).isPresent();
            assertThat(
                    conversations.findGroup(
                        new UserId(PlanSupport.id("u", 7)), PlanSupport.id("r", 7)))
                .isPresent();
            conversations.findDirect(me, other);
            conversations.isMember(group, me);
            conversations.markRead(group, me, 10);
            conversations.markDelivered(me, Map.of(group, 20L));
            conversations.mute(group, me, true);
            assertThat(feed.find(List.of(new MessageId(group, 1)))).hasSize(1);
            var changed = feed.changedAfter(new FeedCursor(Instant.EPOCH, null), 100);
            feed.changedAfter(changed.getLast().cursor(), 100);
            feed.removedSince(Instant.now());
            mongo.find(
                new Query().with(Sort.by("createdAt")).limit(100), Document.class, "outbox");
            // Xoá nhóm: file trước, rồi tin, thành viên, cuộc trò chuyện.
            transaction.executeWithoutResult(
                status -> {
                  videos.lock(me);
                  videos.removeOld(Instant.now(), 500);
                  conversations.lock(group);
                  assertThat(files.removeAll(group)).hasSize(50);
                  messages.removeAll(group);
                  conversations.remove(group);
                });
          });
    }
  }
}
