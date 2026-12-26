package vt.voyager.place_service.adapter.outbound.persistence.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.place_service.domain.repository.GoogleLinkRepository;
import vt.voyager.place_service.domain.value.Coordinates;
import vt.voyager.place_service.domain.value.GoogleLinkItem;
import vt.voyager.place_service.domain.value.GoogleLinkStatus;
import vt.voyager.place_service.domain.value.PlaceId;

/** Hàng đợi {@code google_place_links} (ADR-022); ref {@code GOOGLE} ghi vào {@code place_provider_refs}. */
@Repository
public class JdbcGoogleLinkRepository implements GoogleLinkRepository {
  private final JdbcClient jdbc;

  public JdbcGoogleLinkRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void enqueue(PlaceId place, Instant now) {
    jdbc.sql(
            """
            insert into google_place_links (place_id, next_attempt_at)
            select p.id, :now from places p
             where p.id = :place
               and not exists (select 1 from place_provider_refs g where g.place_id = p.id and g.provider = 'GOOGLE')
            on conflict (place_id) do nothing
            """)
        .param("place", place.value())
        .param("now", Timestamp.from(now))
        .update();
  }

  @Override
  public List<GoogleLinkItem> claimBatch(int limit, Instant now) {
    return jdbc.sql(
            """
            select l.place_id, l.attempts, p.name, p.latitude, p.longitude
              from google_place_links l join places p on p.id = l.place_id
             where l.status = 'PENDING' and l.next_attempt_at <= :now
             order by l.next_attempt_at, l.place_id
             limit :limit
            """)
        .param("now", Timestamp.from(now))
        .param("limit", limit)
        .query(
            (rs, row) -> {
              BigDecimal lat = rs.getBigDecimal("latitude");
              BigDecimal lon = rs.getBigDecimal("longitude");
              return new GoogleLinkItem(
                  new PlaceId(rs.getObject("place_id", UUID.class)),
                  rs.getString("name"),
                  lat == null || lon == null ? null : new Coordinates(lat.doubleValue(), lon.doubleValue()),
                  rs.getInt("attempts"));
            })
        .list();
  }

  @Override
  public Optional<PlaceId> ownerOf(String googlePlaceId) {
    return jdbc.sql("select place_id from place_provider_refs where provider = 'GOOGLE' and external_id = ?")
        .param(googlePlaceId)
        .query((rs, row) -> new PlaceId(rs.getObject("place_id", UUID.class)))
        .optional();
  }

  @Override
  public boolean link(PlaceId place, String googlePlaceId) {
    int inserted =
        jdbc.sql(
            "insert into place_provider_refs (place_id, provider, external_id) values (?, 'GOOGLE', ?)"
                + " on conflict do nothing")
        .params(place.value(), googlePlaceId)
        .update();
    if (inserted == 0) {
      return false;
    }
    jdbc.sql(
            "update google_place_links set status = 'LINKED', google_place_id = ?, last_error = null,"
                + " updated_at = now() where place_id = ?")
        .params(googlePlaceId, place.value())
        .update();
    return true;
  }

  @Override
  public void mark(PlaceId place, GoogleLinkStatus status) {
    jdbc.sql("update google_place_links set status = ?, updated_at = now() where place_id = ?")
        .params(status.name(), place.value())
        .update();
  }

  @Override
  public void retry(PlaceId place, int attempts, Instant nextAttemptAt, String error) {
    jdbc.sql(
            "update google_place_links set attempts = ?, next_attempt_at = ?, last_error = ?, updated_at = now()"
                + " where place_id = ?")
        .params(attempts, Timestamp.from(nextAttemptAt), error, place.value())
        .update();
  }

  @Override
  public void fail(PlaceId place, int attempts, String error) {
    jdbc.sql(
            "update google_place_links set status = 'FAILED', attempts = ?, last_error = ?, updated_at = now()"
                + " where place_id = ?")
        .params(attempts, error, place.value())
        .update();
  }
}
