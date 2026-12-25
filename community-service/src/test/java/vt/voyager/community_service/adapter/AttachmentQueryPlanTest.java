package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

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
import vt.voyager.community_service.adapter.outbound.persistence.repository.AttachmentRepositoryImpl;
import vt.voyager.community_service.adapter.outbound.persistence.repository.ConversationRepositoryImpl;
import vt.voyager.community_service.adapter.outbound.persistence.repository.MessageRepositoryImpl;
import vt.voyager.community_service.domain.value.GalleryCursor;
import vt.voyager.community_service.domain.value.GalleryWindow;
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
      var messages = new MessageRepositoryImpl(measured);
      var files = new AttachmentRepositoryImpl(measured);
      var conversations = new ConversationRepositoryImpl(measured);
      var owner = new UserId(user);

      assertThat(messages.find(conversation, MessageWindow.of(null, null, null, 50)))
          .hasSize(50);
      messages.find(conversation, MessageWindow.of(301L, null, null, 50));
      messages.find(conversation, 300);
      messages.findSent(conversation, owner, UUID.randomUUID());
      assertThat(conversations.summaries(owner, null, 21)).hasSize(21);
      assertThat(files.gallery(conversation, GalleryWindow.of(null, 30), 31)).hasSize(31);
      files.gallery(conversation, GalleryWindow.of(new GalleryCursor(300, 4), 30), 31);
      files.sendable(conversation, owner, List.of(UUID.randomUUID()), Instant.now());
      files.attach(
          conversation, owner, List.of(UUID.randomUUID()), 501, Instant.now(), Instant.now());
      files.removeOf(conversation, 200);
      files.removeAbandoned(Instant.now(), 500);
      files.failStuck(Instant.now(), 500);

      var log = postgres.getLogs();
      System.out.println(log.substring(log.indexOf("duration:")));
      assertThat(log)
          .contains("message_attachments_message", "message_attachments_unfinished")
          .doesNotContainPattern(Pattern.compile("Seq Scan on (messages|message_attachments)\\b"));
    }
  }
}
