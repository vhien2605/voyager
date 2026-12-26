package vt.voyager.place_service.adapter.outbound.persistence.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.place_service.domain.repository.PhotoCategoryRepository;
import vt.voyager.place_service.domain.value.CommonsCategoryName;
import vt.voyager.place_service.domain.value.PhotoCategory;
import vt.voyager.place_service.domain.value.PhotoCategorySource;
import vt.voyager.place_service.domain.value.PlaceId;

/** Hàng đợi {@code photo_categories} (ADR-024). */
@Repository
public class JdbcPhotoCategoryRepository implements PhotoCategoryRepository {
  private final JdbcClient jdbc;

  public JdbcPhotoCategoryRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean enqueue(PlaceId place, PhotoCategorySource source, CommonsCategoryName name, Instant now) {
    return jdbc.sql(
                """
                insert into photo_categories (id, place_id, source, title, next_attempt_at)
                select :id, p.id, :source, :title, :now from places p where p.id = :place
                on conflict (place_id, title) do nothing
                """)
            .param("id", UUID.randomUUID())
            .param("place", place.value())
            .param("source", source.name())
            .param("title", name.title())
            .param("now", Timestamp.from(now))
            .update()
        > 0;
  }

  @Override
  public Optional<PhotoCategory> claimOne(Instant now) {
    return jdbc.sql(
            """
            select id, place_id, title, attempts from photo_categories
             where status = 'PENDING' and next_attempt_at <= :now
             order by next_attempt_at, created_at, id
             limit 1
            """)
        .param("now", Timestamp.from(now))
        .query(
            (rs, row) ->
                new PhotoCategory(
                    rs.getObject("id", UUID.class),
                    new PlaceId(rs.getObject("place_id", UUID.class)),
                    new CommonsCategoryName(rs.getString("title")),
                    rs.getInt("attempts")))
        .optional();
  }

  @Override
  public void expanded(UUID id, int filesFound) {
    jdbc.sql(
            "update photo_categories set status = 'EXPANDED', files_found = ?, last_error = null,"
                + " updated_at = now() where id = ?")
        .params(filesFound, id)
        .update();
  }

  @Override
  public void notFound(UUID id) {
    jdbc.sql("update photo_categories set status = 'NOT_FOUND', updated_at = now() where id = ?")
        .param(id)
        .update();
  }

  @Override
  public void retry(UUID id, int attempts, Instant nextAttemptAt, String error) {
    jdbc.sql(
            "update photo_categories set attempts = ?, next_attempt_at = ?, last_error = ?, updated_at = now()"
                + " where id = ?")
        .params(attempts, Timestamp.from(nextAttemptAt), error, id)
        .update();
  }

  @Override
  public void fail(UUID id, int attempts, String error) {
    jdbc.sql(
            "update photo_categories set status = 'FAILED', attempts = ?, last_error = ?, updated_at = now()"
                + " where id = ?")
        .params(attempts, error, id)
        .update();
  }
}
