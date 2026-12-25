package vt.voyager.place_service.adapter.outbound.persistence.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.place_service.domain.repository.WikidataEnrichmentRepository;
import vt.voyager.place_service.domain.value.DataSource;
import vt.voyager.place_service.domain.value.EnrichmentItem;
import vt.voyager.place_service.domain.value.PlaceId;

/** Hàng đợi {@code wikidata_enrichment} (ADR-016); mỗi lệnh ghi Place cũng ghi nguồn trường. */
@Repository
public class JdbcWikidataEnrichmentRepository implements WikidataEnrichmentRepository {
  private final JdbcClient jdbc;

  public JdbcWikidataEnrichmentRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void enqueueIfNeeded(PlaceId id, Instant now) {
    jdbc.sql(
            """
            insert into wikidata_enrichment (place_id, qid, next_attempt_at)
            select r.place_id, r.external_id, :now
              from place_provider_refs r
              join places p on p.id = r.place_id
             where r.place_id = :id
               and r.provider = 'WIKIDATA'
               and r.external_id ~ '^Q[1-9][0-9]{0,11}$'
               and (p.description is null or p.name !~ '[^\\x01-\\x7F]')
            on conflict (place_id) do nothing
            """)
        .param("id", id.value())
        .param("now", Timestamp.from(now))
        .update();
  }

  @Override
  public long countForRun(UUID runId) {
    return jdbc.sql(
            "select count(*) from ingest_candidates c join wikidata_enrichment w on w.place_id = c.place_id"
                + " where c.run_id = ? and c.outcome in ('CREATED', 'MERGED')")
        .param(runId)
        .query(Long.class)
        .single();
  }

  @Override
  public List<EnrichmentItem> claimBatch(int limit, Instant now) {
    return jdbc.sql(
            """
            select w.place_id, w.qid, w.attempts, p.name,
                   p.description is not null as has_description, s.source as name_source
              from wikidata_enrichment w
              join places p on p.id = w.place_id
              left join place_field_sources s on s.place_id = w.place_id and s.field = 'NAME'
             where w.status = 'PENDING' and w.next_attempt_at <= :now
             order by w.next_attempt_at, w.place_id
             limit :limit
            """)
        .param("now", Timestamp.from(now))
        .param("limit", limit)
        .query(
            (rs, row) -> {
              String source = rs.getString("name_source");
              return new EnrichmentItem(
                  new PlaceId(rs.getObject("place_id", UUID.class)),
                  rs.getString("qid"),
                  rs.getInt("attempts"),
                  rs.getString("name"),
                  rs.getBoolean("has_description"),
                  source == null ? null : DataSource.valueOf(source));
            })
        .list();
  }

  @Override
  public void fillDescription(PlaceId id, String description) {
    int updated =
        jdbc.sql(
                "update places set description = ?, updated_at = now()"
                    + " where id = ? and description is null")
            .params(description, id.value())
            .update();
    if (updated > 0) {
      source(id, "DESCRIPTION");
    }
  }

  @Override
  public void rename(PlaceId id, String name) {
    jdbc.sql("update places set name = ?, updated_at = now() where id = ?")
        .params(name, id.value())
        .update();
    source(id, "NAME");
  }

  private void source(PlaceId id, String field) {
    jdbc.sql(
            "insert into place_field_sources (place_id, field, source) values (?, ?, 'WIKIDATA')"
                + " on conflict (place_id, field) do update set source = excluded.source")
        .params(id.value(), field)
        .update();
  }

  @Override
  public void markDone(PlaceId id) {
    jdbc.sql(
            "update wikidata_enrichment set status = 'DONE', last_error = null, updated_at = now()"
                + " where place_id = ?")
        .param(id.value())
        .update();
  }

  @Override
  public void markRetry(PlaceId id, int attempts, Instant nextAttemptAt, String error) {
    jdbc.sql(
            "update wikidata_enrichment set attempts = ?, next_attempt_at = ?, last_error = ?,"
                + " updated_at = now() where place_id = ?")
        .params(attempts, Timestamp.from(nextAttemptAt), error, id.value())
        .update();
  }

  @Override
  public void markFailed(PlaceId id, int attempts, String error) {
    jdbc.sql(
            "update wikidata_enrichment set status = 'FAILED', attempts = ?, last_error = ?,"
                + " updated_at = now() where place_id = ?")
        .params(attempts, error, id.value())
        .update();
  }
}
