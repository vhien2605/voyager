package vt.voyager.notification_service.adapter.outbound.persistence.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vt.voyager.notification_service.domain.repository.SocialHistoryRepository;
import vt.voyager.notification_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class SocialHistoryRepositoryImpl implements SocialHistoryRepository {
  private final NamedParameterJdbcTemplate jdbc;

  @Override
  public void closeRequest(UUID requestId, Instant at) {
    jdbc.update(
        "insert into closed_requests values (:request, :at) on conflict do nothing",
        Map.of("request", requestId, "at", Timestamp.from(at)));
  }

  @Override
  public boolean isClosed(UUID requestId) {
    return jdbc.queryForObject(
        "select exists (select 1 from closed_requests where request_id = :request)",
        Map.of("request", requestId),
        Boolean.class);
  }

  @Override
  public void cutOff(UserId one, UserId other, Instant at) {
    jdbc.update(
        "insert into pair_cutoffs as c values"
            + " (least(:one::uuid, :other::uuid), greatest(:one::uuid, :other::uuid), :at)"
            + " on conflict (user_low, user_high)"
            + " do update set blocked_at = greatest(c.blocked_at, excluded.blocked_at)",
        pair(one, other, at));
  }

  @Override
  public boolean isBeforeCutOff(UserId one, UserId other, Instant at) {
    return jdbc.queryForObject(
        "select exists (select 1 from pair_cutoffs"
            + " where user_low = least(:one::uuid, :other::uuid)"
            + " and user_high = greatest(:one::uuid, :other::uuid) and blocked_at >= :at)",
        pair(one, other, at),
        Boolean.class);
  }

  @Override
  public void purge(Instant before) {
    var limit = Map.of("before", Timestamp.from(before));
    jdbc.update("delete from closed_requests where closed_at < :before", limit);
    jdbc.update("delete from pair_cutoffs where blocked_at < :before", limit);
  }

  private static Map<String, Object> pair(UserId one, UserId other, Instant at) {
    return Map.of("one", one.value(), "other", other.value(), "at", Timestamp.from(at));
  }
}
