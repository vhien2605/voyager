package vt.voyager.place_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.place_service.domain.exception.IngestRunActiveException;
import vt.voyager.place_service.domain.repository.IngestRunRepository;
import vt.voyager.place_service.domain.value.IngestCounters;
import vt.voyager.place_service.domain.value.IngestRun;
import vt.voyager.place_service.domain.value.IngestStage;
import vt.voyager.place_service.domain.value.IngestStatus;
import vt.voyager.place_service.domain.value.PbfFile;
import vt.voyager.place_service.domain.value.SkipReason;

/** Bảng {@code ingest_runs} làm hàng đợi (ADR-010). */
@Repository
public class JdbcIngestRunRepository implements IngestRunRepository {
  private static final String COLUMNS =
      "id, province_code, status, stage, source_path, source_date, source_md5, counters::text as"
          + " counters, error, requested_at, started_at, finished_at, heartbeat_at";

  private final JdbcClient jdbc;

  public JdbcIngestRunRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public IngestRun insertPending(UUID id, String province, Instant now) {
    try {
      return jdbc.sql(
              "insert into ingest_runs (id, province_code, status, stage, counters, requested_at)"
                  + " values (?, ?, 'PENDING', 'DOWNLOAD', cast(? as jsonb), ?) returning "
                  + COLUMNS)
          .params(id, province, toJson(IngestCounters.empty()), Timestamp.from(now))
          .query(JdbcIngestRunRepository::run)
          .single();
    } catch (DuplicateKeyException e) {
      // Hai request cùng lúc: partial unique index chặn request thứ hai (EC-003).
      throw new IngestRunActiveException(activeRun(province).orElse(null));
    }
  }

  @Override
  public Optional<UUID> activeRun(String province) {
    return jdbc.sql(
            "select id from ingest_runs where province_code = ?"
                + " and status in ('PENDING', 'RUNNING')")
        .param(province)
        .query(UUID.class)
        .optional();
  }

  @Override
  public Optional<IngestRun> claimNext(Instant now, Instant staleBefore) {
    return jdbc.sql(
            "update ingest_runs set status = 'RUNNING', started_at = coalesce(started_at, :now),"
                + " heartbeat_at = :now where id = (select id from ingest_runs"
                + " where status = 'PENDING' or (status = 'RUNNING' and heartbeat_at < :stale)"
                + " order by requested_at limit 1 for update skip locked) returning "
                + COLUMNS)
        .param("now", Timestamp.from(now))
        .param("stale", Timestamp.from(staleBefore))
        .query(JdbcIngestRunRepository::run)
        .optional();
  }

  @Override
  public void recordSource(UUID id, PbfFile file) {
    jdbc.sql(
            "update ingest_runs set source_path = ?, source_date = ?, source_md5 = ? where id = ?")
        .params(file.path().toString(), file.sourceDate(), file.md5(), id)
        .update();
  }

  @Override
  public void updateStage(UUID id, IngestStage stage, IngestCounters counters, Instant now) {
    jdbc.sql(
            "update ingest_runs set stage = ?, counters = cast(? as jsonb), heartbeat_at = ?"
                + " where id = ?")
        .params(stage.name(), toJson(counters), Timestamp.from(now), id)
        .update();
  }

  @Override
  public void heartbeat(UUID id, Instant now) {
    jdbc.sql("update ingest_runs set heartbeat_at = ? where id = ?")
        .params(Timestamp.from(now), id)
        .update();
  }

  @Override
  public void finish(
      UUID id, IngestStatus status, String error, IngestCounters counters, Instant now) {
    jdbc.sql(
            "update ingest_runs set status = ?, error = ?, counters = cast(? as jsonb),"
                + " finished_at = ?, heartbeat_at = ?,"
                + " stage = case when ? = 'SUCCEEDED' then 'DONE' else stage end where id = ?")
        .params(
            status.name(),
            error,
            toJson(counters),
            Timestamp.from(now),
            Timestamp.from(now),
            status.name(),
            id)
        .update();
  }

  @Override
  public Optional<IngestRun> findById(UUID id) {
    return jdbc.sql("select " + COLUMNS + " from ingest_runs where id = ?")
        .param(id)
        .query(JdbcIngestRunRepository::run)
        .optional();
  }

  private static IngestRun run(ResultSet rs, int n) throws SQLException {
    return new IngestRun(
        rs.getObject("id", UUID.class),
        rs.getString("province_code"),
        IngestStatus.valueOf(rs.getString("status")),
        IngestStage.valueOf(rs.getString("stage")),
        rs.getString("source_path"),
        rs.getObject("source_date", LocalDate.class),
        rs.getString("source_md5"),
        fromJson(rs.getString("counters")),
        rs.getString("error"),
        instant(rs, "requested_at"),
        instant(rs, "started_at"),
        instant(rs, "finished_at"),
        instant(rs, "heartbeat_at"));
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    Timestamp value = rs.getTimestamp(column);
    return value == null ? null : value.toInstant();
  }

  /** Số đếm chỉ gồm số nguyên và một object lồng, nên ghi tay, không cần thư viện JSON. */
  static String toJson(IngestCounters c) {
    var skipped = new StringBuilder();
    for (SkipReason reason : SkipReason.values()) {
      if (!skipped.isEmpty()) {
        skipped.append(',');
      }
      skipped.append('"').append(reason.name()).append("\":").append(c.skipped().get(reason));
    }
    return "{\"read\":%d,\"created\":%d,\"merged\":%d,\"enriched\":%d,\"ambiguous\":%d,\"failed\":%d,\"skipped\":{%s},\"openingHoursUnparsed\":%d}"
        .formatted(
            c.read(), c.created(), c.merged(), c.enriched(), c.ambiguous(), c.failed(), skipped,
            c.openingHoursUnparsed());
  }

  static IngestCounters fromJson(String json) {
    var skipped = new EnumMap<SkipReason, Long>(SkipReason.class);
    for (SkipReason reason : SkipReason.values()) {
      skipped.put(reason, number(json, reason.name()));
    }
    return new IngestCounters(
        number(json, "read"),
        number(json, "created"),
        number(json, "merged"),
        number(json, "enriched"),
        number(json, "ambiguous"),
        number(json, "failed"),
        Map.copyOf(skipped),
        number(json, "openingHoursUnparsed"));
  }

  private static long number(String json, String key) {
    var m = Pattern.compile("\"" + key + "\"\\s*:\\s*(\\d+)").matcher(json);
    return m.find() ? Long.parseLong(m.group(1)) : 0;
  }
}
