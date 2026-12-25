package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.domain.aggregate.VideoQuota;
import vt.voyager.community_service.domain.aggregate.VideoUse;
import vt.voyager.community_service.domain.repository.VideoQuotaRepository;
import vt.voyager.community_service.domain.value.AttachmentId;
import vt.voyager.community_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class VideoQuotaRepositoryImpl implements VideoQuotaRepository {
  private final JdbcClient jdbc;

  @Override
  public VideoQuota lock(UserId owner) {
    // Xin song song đều thấy còn lượt (write skew): khoá tư vấn theo người, nhả khi giao dịch xong.
    // Chưa có dòng nào để khoá, và Spring không có sẵn loại khoá này của PostgreSQL.
    jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:key, 0))")
        .param("key", "video:" + owner.value())
        .query()
        .singleRow();
    var uses =
        jdbc.sql(
                "select attachment_id, requested_at, sent_at from video_sends"
                    + " where owner_id = :owner")
            .param("owner", owner.value())
            .query(
                (rs, row) -> {
                  var sent = rs.getObject("sent_at", OffsetDateTime.class);
                  return VideoUse.reconstitute(
                      new AttachmentId(rs.getObject("attachment_id", UUID.class)),
                      rs.getObject("requested_at", OffsetDateTime.class).toInstant(),
                      sent == null ? null : sent.toInstant());
                })
            .list();
    return VideoQuota.reconstitute(owner, uses);
  }

  @Override
  public void save(VideoQuota quota) {
    // Vượt 20 lượt (write skew): quota được đọc và ghi dưới khoá người của lock().
    for (var use : quota.added()) {
      jdbc.sql(
              "insert into video_sends (attachment_id, owner_id, requested_at)"
                  + " values (:id, :owner, :at)")
          .param("id", use.id().value())
          .param("owner", quota.id().value())
          .param("at", use.askedAt().atOffset(ZoneOffset.UTC))
          .update();
    }
    for (var use : quota.changed()) {
      jdbc.sql("update video_sends set sent_at = :at where attachment_id = :id")
          .param("id", use.id().value())
          .param("at", use.sentAt().atOffset(ZoneOffset.UTC))
          .update();
    }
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
