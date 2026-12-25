package vt.voyager.community_service.adapter;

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
import vt.voyager.community_service.adapter.outbound.persistence.repository.AttachmentRepositoryImpl;
import vt.voyager.community_service.adapter.outbound.persistence.repository.ConversationQueryAdapter;
import vt.voyager.community_service.adapter.outbound.persistence.repository.ConversationRepositoryImpl;
import vt.voyager.community_service.adapter.outbound.persistence.repository.MessageQueryAdapter;
import vt.voyager.community_service.adapter.outbound.persistence.repository.MessageRepositoryImpl;
import vt.voyager.community_service.domain.value.ConversationId;
import vt.voyager.community_service.domain.value.MessageWindow;
import vt.voyager.community_service.domain.value.UserId;

/**
 * Kế hoạch của danh sách, trang tin và các câu lệnh nhóm trên 20.000 nhóm, 1 triệu tin. Chỉ chạy khi
 * gọi {@code -Dexplain=true}.
 */
@EnabledIfSystemProperty(named = "explain", matches = "true")
class GroupQueryPlanTest {

  @Test
  void noGroupQueryScansAWholeTable() {
    try (var postgres = new PostgreSQLContainer("postgres:16-alpine")) {
      postgres.start();
      var dataSource =
          new DriverManagerDataSource(
              postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
      Flyway.configure().dataSource(dataSource).load().migrate();
      var jdbc = JdbcClient.create(dataSource);
      var user = UUID.randomUUID();
      jdbc.sql(
              "insert into conversations (id, kind, name, last_seq, last_message_at, created_at,"
                  + " created_by, client_request_id) select md5('c' || n)::uuid, 'GROUP', 'n', 50,"
                  + " now() - n * interval '1 minute', now(), gen_random_uuid(),"
                  + " md5('r' || n)::uuid from generate_series(1, 20000) n")
          .update();
      // Mỗi nhóm 5 người; người đo ở trong 20 nhóm (ở 200 nhóm, tức 1% bảng, planner
      // chọn quét bảng conversations vì rẻ hơn).
      jdbc.sql(
              "insert into conversation_members (conversation_id, user_id, role, joined_at,"
                  + " joined_seq, joined_position) select md5('c' || n)::uuid,"
                  + " case when p = 1 and n <= 20 then :user else gen_random_uuid() end,"
                  + " case when p = 1 then 'ADMIN' else 'MEMBER' end, now(), 1, p"
                  + " from generate_series(1, 20000) n, generate_series(1, 5) p")
          .param("user", user)
          .update();
      // Mỗi nhóm 50 tin, tin chia hết cho 10 (gồm tin cuối) là System line.
      jdbc.sql(
              "insert into messages (conversation_id, seq, sender_id, client_message_id, kind,"
                  + " body, sent_at, action, subjects) select md5('c' || c)::uuid, s,"
                  + " gen_random_uuid(), gen_random_uuid(),"
                  + " case when s % 10 = 0 then 'SYSTEM' else 'TEXT' end, '', now(),"
                  + " case when s % 10 = 0 then 'ADDED' end,"
                  + " case when s % 10 = 0 then array[gen_random_uuid()] end"
                  + " from generate_series(1, 20000) c, generate_series(1, 50) s")
          .update();
      jdbc.sql(
              "insert into message_attachments (id, conversation_id, seq, position, owner_id, kind,"
                  + " status, object_key, asset_id, created_at) select gen_random_uuid(),"
                  + " md5('c' || c)::uuid, s * 10 + 1, p, gen_random_uuid(), 'IMAGE', 'READY', 'k',"
                  + " gen_random_uuid(), now() from generate_series(1, 2000) c,"
                  + " generate_series(0, 4) s, generate_series(1, 10) p")
          .update();
      jdbc.sql(
              "insert into message_attachments (id, conversation_id, owner_id, kind, status,"
                  + " object_key, created_at) select gen_random_uuid(), md5('c' || c)::uuid,"
                  + " gen_random_uuid(), 'IMAGE', 'UPLOADING', 'k', now()"
                  + " from generate_series(1, 200) c")
          .update();
      jdbc.sql("analyze").update();
      var database = postgres.getDatabaseName();
      for (var setting :
          List.of(
              "session_preload_libraries = 'auto_explain'",
              "auto_explain.log_min_duration = 0",
              "auto_explain.log_analyze = on",
              "auto_explain.log_nested_statements = on")) {
        jdbc.sql("alter database " + database + " set " + setting).update();
      }
      var conversation = jdbc.sql("select md5('c7')::uuid").query(UUID.class).single();
      var request = jdbc.sql("select md5('r7')::uuid").query(UUID.class).single();
      var creator =
          jdbc.sql("select created_by from conversations where id = :id")
              .param("id", conversation)
              .query(UUID.class)
              .single();
      var measured = JdbcClient.create(dataSource);
      var messages = new MessageRepositoryImpl(measured);
      var shown = new MessageQueryAdapter(measured);
      var list = new ConversationQueryAdapter(measured);
      var group = new ConversationId(conversation);
      var files = new AttachmentRepositoryImpl(measured);
      var conversations = new ConversationRepositoryImpl(measured);

      assertThat(list.summaries(new UserId(user), null, 21)).hasSize(20);
      assertThat(shown.find(group, MessageWindow.of(null, null, null, 50))).hasSize(50);
      assertThat(conversations.find(group)).isPresent();
      assertThat(conversations.findGroup(new UserId(creator), request)).isPresent();
      // Xoá nhóm: file trước, rồi tin, thành viên, cuộc trò chuyện.
      assertThat(files.removeAll(group)).hasSize(50);
      messages.removeAll(group);
      conversations.remove(group);

      var log = postgres.getLogs();
      System.out.println(log.substring(log.indexOf("duration:")));
      assertThat(log)
          .contains("message_attachments_message", "message_attachments_unfinished")
          .doesNotContainPattern(
              Pattern.compile(
                  "Seq Scan on (conversations|conversation_members|messages|message_attachments)\\b"));
    }
  }
}
