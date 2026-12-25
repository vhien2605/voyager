package vt.voyager.community_service.adapter;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.assertThat;
import vt.voyager.community_service.adapter.outbound.persistence.repository.AttachmentQueryAdapter;
import vt.voyager.community_service.adapter.outbound.persistence.repository.AttachmentRepositoryImpl;
import vt.voyager.community_service.adapter.outbound.persistence.repository.ConversationQueryAdapter;
import vt.voyager.community_service.adapter.outbound.persistence.repository.MessageQueryAdapter;
import vt.voyager.community_service.domain.aggregate.Attachment;
import vt.voyager.community_service.domain.value.AttachmentId;
import vt.voyager.community_service.domain.value.AttachmentKind;
import vt.voyager.community_service.domain.value.ConversationId;
import vt.voyager.community_service.domain.value.GalleryCursor;
import vt.voyager.community_service.domain.value.GalleryWindow;
import vt.voyager.community_service.domain.value.MessageId;
import vt.voyager.community_service.domain.value.MessageWindow;
import vt.voyager.community_service.domain.value.UserId;

/**
 * Kế hoạch của đúng các câu lệnh mà repository chạy, trên 1 triệu tin và 100.000 file, ghi bằng
 * auto_explain. Chỉ chạy khi gọi {@code -Dexplain=true}: nạp dữ liệu lâu.
 */
@EnabledIfSystemProperty(named = "explain", matches = "true")
class AttachmentQueryPlanTest {

  @Test
  void noQueryScansAllMessagesOrAllFiles() {
    try (var postgres = new PostgreSQLContainer("postgres:16-alpine")) {
      postgres.start();
      var dataSource =
          new DriverManagerDataSource(
              postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
      Flyway.configure().dataSource(dataSource).load().migrate();
      var jdbc = JdbcClient.create(dataSource);
      var user = UUID.randomUUID();
      // 2.000 cuộc trò chuyện, mỗi cuộc 500 tin; người đo ở trong 200 cuộc.
      jdbc.sql(
              "insert into conversations (id, kind, name, last_seq, last_message_at, created_at)"
                  + " select md5('c' || n)::uuid, 'GROUP', 'n', 500,"
                  + " now() - n * interval '1 minute', now() from generate_series(1, 2000) n")
          .update();
      jdbc.sql(
              "insert into conversation_members (conversation_id, user_id, role, joined_at)"
                  + " select md5('c' || n)::uuid,"
                  + " case when n <= 200 then :user else gen_random_uuid() end, 'MEMBER', now()"
                  + " from generate_series(1, 2000) n")
          .param("user", user)
          .update();
      jdbc.sql(
              "insert into messages (conversation_id, seq, sender_id, client_message_id, kind,"
                  + " body, sent_at) select md5('c' || c)::uuid, s, gen_random_uuid(),"
                  + " gen_random_uuid(), 'TEXT', 'tin', now()"
                  + " from generate_series(1, 2000) c, generate_series(1, 500) s")
          .update();
      // 100.000 file: mỗi cuộc 5 tin, mỗi tin 10 file.
      jdbc.sql(
              "insert into message_attachments (id, conversation_id, seq, position, owner_id, kind,"
                  + " status, object_key, asset_id, created_at) select gen_random_uuid(),"
                  + " md5('c' || c)::uuid, s * 100, p, gen_random_uuid(), 'IMAGE', 'READY', 'k',"
                  + " gen_random_uuid(), now() from generate_series(1, 2000) c,"
                  + " generate_series(1, 5) s, generate_series(1, 10) p")
          .update();
      jdbc.sql("analyze").update();
      var database = postgres.getDatabaseName();
      for (var setting :
          List.of(
              "session_preload_libraries = 'auto_explain'",
              "auto_explain.log_min_duration = 0",
              "auto_explain.log_analyze = on")) {
        jdbc.sql("alter database " + database + " set " + setting).update();
      }
      var conversation =
          jdbc.sql("select md5('c7')::uuid").query(UUID.class).single();
      var measured = JdbcClient.create(dataSource);
      var messages = new MessageQueryAdapter(measured);
      var files = new AttachmentRepositoryImpl(measured);
      var pictures = new AttachmentQueryAdapter(measured);
      var conversations = new ConversationQueryAdapter(measured);
      var talk = new ConversationId(conversation);
      var owner = new UserId(user);

      assertThat(messages.find(talk, MessageWindow.of(null, null, null, 50))).hasSize(50);
      messages.find(talk, MessageWindow.of(301L, null, null, 50));
      messages.find(new MessageId(talk, 300));
      messages.findSent(talk, owner, UUID.randomUUID());
      assertThat(conversations.summaries(owner, null, 21)).hasSize(21);
      assertThat(pictures.gallery(talk, GalleryWindow.of(null, 30), 31)).hasSize(31);
      pictures.gallery(talk, GalleryWindow.of(new GalleryCursor(300, 4), 30), 31);
      var unknown = new AttachmentId(UUID.randomUUID());
      files.find(owner, List.of(unknown));
      files.lock(owner, List.of(unknown));
      files.lock(unknown);
      files.save(
          List.of(
              Attachment.request(unknown, talk, owner, AttachmentKind.IMAGE, Instant.now())));
      files.removeOf(new MessageId(talk, 200));
      files.removeAbandoned(Instant.now(), 500);
      files.lockStuck(Instant.now(), 500);

      var log = postgres.getLogs();
      System.out.println(log.substring(log.indexOf("duration:")));
      assertThat(log)
          .contains("message_attachments_message", "message_attachments_unfinished")
          .doesNotContainPattern(Pattern.compile("Seq Scan on (messages|message_attachments)\\b"));
    }
  }
}
