package vt.voyager.messaging_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.messaging_service.application.port.outbound.AttachmentQueryPort;
import vt.voyager.messaging_service.application.port.outbound.ConversationQueryPort;
import vt.voyager.messaging_service.application.port.outbound.MessageQueryPort;
import vt.voyager.messaging_service.domain.aggregate.Attachment;
import vt.voyager.messaging_service.domain.repository.AttachmentRepository;
import vt.voyager.messaging_service.domain.value.AttachmentId;
import vt.voyager.messaging_service.domain.value.AttachmentKind;
import vt.voyager.messaging_service.domain.value.ConversationId;
import vt.voyager.messaging_service.domain.value.GalleryCursor;
import vt.voyager.messaging_service.domain.value.GalleryWindow;
import vt.voyager.messaging_service.domain.value.MessageId;
import vt.voyager.messaging_service.domain.value.MessageWindow;
import vt.voyager.messaging_service.domain.value.UserId;

/**
 * Kế hoạch của đúng các lệnh mà repository chạy, trên 1 triệu tin và 100.000 file. Chỉ chạy khi gọi
 * {@code -Dexplain=true}: nạp dữ liệu lâu.
 */
@EnabledIfSystemProperty(named = "explain", matches = "true")
class AttachmentQueryPlanTest {

  @Test
  void noQueryScansAllMessagesOrAllFiles() {
    try (var context = MongoTestSupport.start("attachment_plans")) {
      var mongo = context.getBean(MongoTemplate.class);
      var user = UUID.randomUUID();
      // 2.000 cuộc trò chuyện, mỗi cuộc 500 tin; người đo ở trong 200 cuộc.
      PlanSupport.load(mongo, user, 2000, 500, 200);
      var messages = context.getBean(MessageQueryPort.class);
      var files = context.getBean(AttachmentRepository.class);
      var pictures = context.getBean(AttachmentQueryPort.class);
      var conversations = context.getBean(ConversationQueryPort.class);
      var transaction = context.getBean(TransactionTemplate.class);
      var talk = new ConversationId(PlanSupport.id("c", 7));
      var owner = new UserId(user);
      var unknown = new AttachmentId(UUID.randomUUID());

      PlanSupport.assertIndexed(
          mongo,
          () -> {
            assertThat(messages.find(talk, MessageWindow.of(null, null, null, 50))).hasSize(50);
            assertThat(messages.find(talk, MessageWindow.of(301L, null, null, 50))).hasSize(50);
            assertThat(messages.find(new MessageId(talk, 300))).isPresent();
            messages.findSent(talk, owner, UUID.randomUUID());
            assertThat(conversations.summaries(owner, null, 21)).hasSize(21);
            assertThat(pictures.gallery(talk, GalleryWindow.of(null, 30), 31)).hasSize(31);
            assertThat(
                    pictures.gallery(
                        talk, GalleryWindow.of(new GalleryCursor(300, 4), 30), 31))
                .hasSize(23);
            files.find(owner, List.of(unknown));
            transaction.executeWithoutResult(
                status -> {
                  files.lock(owner, List.of(unknown));
                  files.lock(unknown);
                  files.save(
                      List.of(
                          Attachment.request(
                              unknown, talk, owner, AttachmentKind.IMAGE, Instant.now())));
                  assertThat(files.removeOf(new MessageId(talk, 200))).hasSize(10);
                  files.removeAbandoned(Instant.now(), 500);
                  files.lockStuck(Instant.now(), 500);
                });
          });
    }
  }
}
