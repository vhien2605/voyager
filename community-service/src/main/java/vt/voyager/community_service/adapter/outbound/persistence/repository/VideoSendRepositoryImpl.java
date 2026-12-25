package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.domain.repository.VideoSendRepository;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.VideoUse;

@Repository
@RequiredArgsConstructor
public class VideoSendRepositoryImpl implements VideoSendRepository {
  private final JdbcClient jdbc;

  @Override
  public void lock(UserId owner) {
    // Xin song song đều thấy còn lượt (write skew): khoá tư vấn theo người, nhả khi giao dịch xong.
    // Chưa có dòng nào để khoá, và Spring không có sẵn loại khoá này của PostgreSQL.
    jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:key, 0))")
        .param("key", "video:" + owner.value())
        .query()
        .singleRow();
  }

  @Override
  public List<VideoUse> uses(UserId owner) {
    return jdbc.sql("select requested_at, sent_at from video_sends where owner_id = :owner")
        .param("owner", owner.value())
        .query(
            (rs, row) -> {
              var sent = rs.getObject("sent_at", OffsetDateTime.class);
              return new VideoUse(
                  rs.getObject("requested_at", OffsetDateTime.class).toInstant(),
                  sent == null ? null : sent.toInstant());
            })
        .list();
  }

  @Override
  public void add(UUID attachmentId, UserId owner, Instant askedAt) {
    jdbc.sql(
            "insert into video_sends (attachment_id, owner_id, requested_at)"
                + " values (:id, :owner, :at)")
        .param("id", attachmentId)
        .param("owner", owner.value())
        .param("at", askedAt.atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public void markSent(UUID attachmentId, Instant at) {
    jdbc.sql("update video_sends set sent_at = :at where attachment_id = :id")
        .param("id", attachmentId)
        .param("at", at.atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public int removeOld(Instant before, int limit) {
    return jdbc.sql(
            "delete from video_sends where attachment_id in (select attachment_id from video_sends"
                + " where coalesce(sent_at, requested_at) < :before"
                + " limit :limit for update skip locked)")
        .param("before", before.atOffset(ZoneOffset.UTC))
        .param("limit", limit)
        .update();
  }
}
