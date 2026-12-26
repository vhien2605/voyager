package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.community_service.domain.aggregate.Publishing;
import vt.voyager.community_service.domain.repository.PublishingRepository;
import vt.voyager.community_service.domain.value.AttachmentId;
import vt.voyager.community_service.domain.value.Draft;
import vt.voyager.community_service.domain.value.Mention;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.PostVisibility;
import vt.voyager.community_service.domain.value.PublishingKind;
import vt.voyager.community_service.domain.value.PublishingState;
import vt.voyager.community_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class PublishingRepositoryImpl implements PublishingRepository {
  private static final String SELECT = "select * from post_publishings";

  /** Dạng của cột {@code draft}; bên đọc nội dung cho chỉ mục dùng đúng các tên này. */
  private record DraftJson(
      String text, String visibility, List<UUID> attachmentIds, List<MentionJson> mentions) {}

  private record MentionJson(int number, UUID userId) {}

  private final JdbcClient jdbc;
  private final JsonMapper json;

  @Override
  public void save(Publishing publishing) {
    // Người gọi đã khoá dòng bài, nên hai lượt không ghi đè nhau (lost update).
    var draft = publishing.draft();
    jdbc.sql(
            "insert into post_publishings"
                + " (post_id, kind, state, version, deadline_at, draft, notified, failed_at)"
                + " values (:post, :kind, :state, :version, :deadline, :draft::jsonb,"
                + " :notified::jsonb, :failed)"
                + " on conflict (post_id) do update set kind = excluded.kind,"
                + " state = excluded.state, version = excluded.version,"
                + " deadline_at = excluded.deadline_at, draft = excluded.draft,"
                + " notified = excluded.notified, failed_at = excluded.failed_at")
        .param("post", publishing.id().value())
        .param("kind", publishing.kind().name())
        .param("state", publishing.state().name())
        .param("version", publishing.version())
        .param("deadline", at(publishing.deadlineAt()))
        .param("draft", draft == null ? null : json.writeValueAsString(stored(draft)), Types.VARCHAR)
        .param(
            "notified",
            json.writeValueAsString(publishing.notified().stream().map(UserId::value).toList()))
        .param("failed", at(publishing.failedAt()), Types.TIMESTAMP_WITH_TIMEZONE)
        .update();
  }

  @Override
  public Optional<Publishing> find(PostId post) {
    return jdbc.sql(SELECT + " where post_id = :post")
        .param("post", post.value())
        .query(this::publishing)
        .optional();
  }

  @Override
  public List<Publishing> find(Collection<PostId> posts) {
    return jdbc.sql(SELECT + " where post_id = any(:ids::uuid[])")
        .param("ids", posts.stream().map(it -> it.value().toString()).toArray(String[]::new))
        .query(this::publishing)
        .list();
  }

  @Override
  public List<Publishing> overdue(Instant now, int limit) {
    return jdbc.sql(
            SELECT
                + " where state = 'WAITING' and deadline_at <= :now order by deadline_at"
                + " limit :limit")
        .param("now", at(now))
        .param("limit", limit)
        .query(this::publishing)
        .list();
  }

  @Override
  public List<Publishing> failedBefore(Instant before, int limit) {
    return jdbc.sql(
            SELECT
                + " where state = 'FAILED' and failed_at < :before order by failed_at"
                + " limit :limit")
        .param("before", at(before))
        .param("limit", limit)
        .query(this::publishing)
        .list();
  }

  @Override
  public void remove(PostId post) {
    jdbc.sql("delete from post_publishings where post_id = :post")
        .param("post", post.value())
        .update();
  }

  private Publishing publishing(ResultSet rs, int row) throws SQLException {
    var draft = rs.getString("draft");
    var failed = rs.getObject("failed_at", OffsetDateTime.class);
    return Publishing.reconstitute(
        new PostId(rs.getObject("post_id", UUID.class)),
        PublishingKind.valueOf(rs.getString("kind")),
        PublishingState.valueOf(rs.getString("state")),
        rs.getLong("version"),
        rs.getObject("deadline_at", OffsetDateTime.class).toInstant(),
        draft == null ? null : draft(json.readValue(draft, DraftJson.class)),
        Arrays.stream(json.readValue(rs.getString("notified"), UUID[].class))
            .map(UserId::new)
            .toList(),
        failed == null ? null : failed.toInstant());
  }

  private static DraftJson stored(Draft draft) {
    return new DraftJson(
        draft.text(),
        draft.visibility().name(),
        draft.attachmentIds().stream().map(AttachmentId::value).toList(),
        draft.mentions().stream()
            .map(it -> new MentionJson(it.number(), it.user().value()))
            .toList());
  }

  private static Draft draft(DraftJson stored) {
    return new Draft(
        stored.text(),
        PostVisibility.valueOf(stored.visibility()),
        stored.attachmentIds().stream().map(AttachmentId::new).toList(),
        stored.mentions().stream()
            .map(it -> new Mention(it.number(), new UserId(it.userId())))
            .toList());
  }

  private static OffsetDateTime at(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }
}
