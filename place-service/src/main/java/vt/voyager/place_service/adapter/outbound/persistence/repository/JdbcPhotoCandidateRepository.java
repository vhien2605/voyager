package vt.voyager.place_service.adapter.outbound.persistence.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.place_service.domain.repository.PhotoCandidateRepository;
import vt.voyager.place_service.domain.value.CommonsFileName;
import vt.voyager.place_service.domain.value.ExistingPhoto;
import vt.voyager.place_service.domain.value.NewPhoto;
import vt.voyager.place_service.domain.value.PhotoCandidate;
import vt.voyager.place_service.domain.value.PhotoCandidateSource;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.RejectReason;

/** Hàng đợi {@code photo_candidates} (ADR-019); ảnh được chèn vào {@code place_photos} PENDING. */
@Repository
public class JdbcPhotoCandidateRepository implements PhotoCandidateRepository {
  private final JdbcClient jdbc;

  public JdbcPhotoCandidateRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /**
   * {@code created_at} lấy {@code clock_timestamp()} để các file cùng lượt (ví dụ của một category)
   * giữ đúng thứ tự gửi vào khi lấy lô.
   */
  @Override
  public boolean enqueue(
      PlaceId place, PhotoCandidateSource source, CommonsFileName file, Integer positionHint, Instant now) {
    return jdbc.sql(
                """
                insert into photo_candidates
                       (id, place_id, source, file_title, position_hint, next_attempt_at, created_at)
                select :id, p.id, :source, :file, :hint, :now, clock_timestamp() from places p where p.id = :place
                on conflict (place_id, file_title) do nothing
                """)
            .param("id", UUID.randomUUID())
            .param("place", place.value())
            .param("source", source.name())
            .param("file", file.title())
            .param("hint", positionHint)
            .param("now", Timestamp.from(now))
            .update()
        > 0;
  }

  @Override
  public int enqueueCurated(Instant now) {
    return jdbc.sql(
            """
            insert into photo_candidates (id, place_id, source, file_title, position_hint, next_attempt_at)
            select gen_random_uuid(), r.place_id, 'CURATED', c.file_title, c.position, :now
              from curated_place_photos c
              join place_provider_refs r on r.provider = 'OSM' and r.external_id = c.osm_ref
            on conflict (place_id, file_title) do nothing
            """)
        .param("now", Timestamp.from(now))
        .update();
  }

  @Override
  public List<PhotoCandidate> claimBatch(int limit, Instant now) {
    return jdbc.sql(
            """
            select id, place_id, source, file_title, position_hint, attempts
              from photo_candidates
             where status = 'PENDING' and next_attempt_at <= :now
             order by case source when 'CURATED' then 0 when 'WIKIDATA_P18' then 1
                                  when 'OSM_TAG' then 2 else 3 end,
                      created_at, id
             limit :limit
            """)
        .param("now", Timestamp.from(now))
        .param("limit", limit)
        .query(
            (rs, row) ->
                new PhotoCandidate(
                    rs.getObject("id", UUID.class),
                    new PlaceId(rs.getObject("place_id", UUID.class)),
                    PhotoCandidateSource.valueOf(rs.getString("source")),
                    new CommonsFileName(rs.getString("file_title")),
                    (Integer) rs.getObject("position_hint"),
                    rs.getInt("attempts")))
        .list();
  }

  @Override
  public List<ExistingPhoto> existingPhotos(PlaceId place) {
    return jdbc.sql("select position, source_page_url, status from place_photos where place_id = ?")
        .param(place.value())
        .query(
            (rs, row) ->
                new ExistingPhoto(
                    rs.getInt("position"), rs.getString("source_page_url"), "REMOVED".equals(rs.getString("status"))))
        .list();
  }

  @Override
  public void resolve(UUID candidate, PlaceId place, UUID photoId, NewPhoto photo) {
    jdbc.sql(
            """
            insert into place_photos (id, place_id, position, source, source_page_url, thumb_source_url,
                                      display_source_url, author, license, license_url, status)
            values (:id, :place, :position, 'WIKIMEDIA_COMMONS', :page, :thumb, :display, :author,
                    :license, :licenseUrl, 'PENDING')
            """)
        .param("id", photoId)
        .param("place", place.value())
        .param("position", photo.position())
        .param("page", photo.sourcePageUrl())
        .param("thumb", photo.thumbSourceUrl())
        .param("display", photo.displaySourceUrl())
        .param("author", photo.author())
        .param("license", photo.license())
        .param("licenseUrl", photo.licenseUrl())
        .update();
    jdbc.sql(
            "update photo_candidates set status = 'RESOLVED', photo_id = ?, reason = null, updated_at = now()"
                + " where id = ?")
        .params(photoId, candidate)
        .update();
  }

  @Override
  public void reject(UUID candidate, RejectReason reason) {
    jdbc.sql("update photo_candidates set status = 'REJECTED', reason = ?, updated_at = now() where id = ?")
        .params(reason.name(), candidate)
        .update();
  }

  @Override
  public void retry(UUID candidate, int attempts, Instant nextAttemptAt, String error) {
    jdbc.sql(
            "update photo_candidates set attempts = ?, next_attempt_at = ?, reason = ?, updated_at = now()"
                + " where id = ?")
        .params(attempts, Timestamp.from(nextAttemptAt), error, candidate)
        .update();
  }

  @Override
  public void fail(UUID candidate, int attempts, String error) {
    jdbc.sql(
            "update photo_candidates set status = 'FAILED', attempts = ?, reason = ?, updated_at = now()"
                + " where id = ?")
        .params(attempts, error, candidate)
        .update();
  }
}
