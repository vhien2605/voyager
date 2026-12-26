package vt.voyager.place_service.adapter.outbound.persistence.repository;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.place_service.domain.repository.PhotoCoverageRepository;
import vt.voyager.place_service.domain.value.CuratedUnlinked;
import vt.voyager.place_service.domain.value.GoogleLinkStatus;
import vt.voyager.place_service.domain.value.PhotoCandidateSource;
import vt.voyager.place_service.domain.value.PhotoCandidateStatus;
import vt.voyager.place_service.domain.value.PhotoCategoryStatus;
import vt.voyager.place_service.domain.value.RejectReason;

/** Số đếm cho {@code GET /internal/photo-coverage} (FR-009). */
@Repository
public class JdbcPhotoCoverageRepository implements PhotoCoverageRepository {
  private final JdbcClient jdbc;

  public JdbcPhotoCoverageRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Map<PhotoCandidateSource, Map<PhotoCandidateStatus, Long>> candidateCounts() {
    Map<PhotoCandidateSource, Map<PhotoCandidateStatus, Long>> counts = new EnumMap<>(PhotoCandidateSource.class);
    jdbc.sql("select source, status, count(*) as n from photo_candidates group by source, status")
        .query(
            rs -> {
              counts
                  .computeIfAbsent(
                      PhotoCandidateSource.valueOf(rs.getString("source")),
                      k -> new EnumMap<>(PhotoCandidateStatus.class))
                  .put(PhotoCandidateStatus.valueOf(rs.getString("status")), rs.getLong("n"));
            });
    return counts;
  }

  @Override
  public Map<RejectReason, Long> rejectedCounts() {
    Map<RejectReason, Long> counts = new EnumMap<>(RejectReason.class);
    jdbc.sql("select reason, count(*) as n from photo_candidates where status = 'REJECTED' group by reason")
        .query(rs -> {
          counts.put(RejectReason.valueOf(rs.getString("reason")), rs.getLong("n"));
        });
    return counts;
  }

  @Override
  public Map<PhotoCategoryStatus, Long> categoryCounts() {
    Map<PhotoCategoryStatus, Long> counts = new EnumMap<>(PhotoCategoryStatus.class);
    jdbc.sql("select status, count(*) as n from photo_categories group by status")
        .query(rs -> {
          counts.put(PhotoCategoryStatus.valueOf(rs.getString("status")), rs.getLong("n"));
        });
    return counts;
  }

  @Override
  public Map<GoogleLinkStatus, Long> googleLinkCounts() {
    Map<GoogleLinkStatus, Long> counts = new EnumMap<>(GoogleLinkStatus.class);
    jdbc.sql("select status, count(*) as n from google_place_links group by status")
        .query(rs -> {
          counts.put(GoogleLinkStatus.valueOf(rs.getString("status")), rs.getLong("n"));
        });
    return counts;
  }

  @Override
  public List<CuratedUnlinked> curatedUnlinked() {
    return jdbc.sql(
            """
            select c.osm_ref, c.file_title, c.note from curated_place_photos c
             where not exists (select 1 from place_provider_refs r
                                where r.provider = 'OSM' and r.external_id = c.osm_ref)
             order by c.osm_ref, c.file_title
            """)
        .query((rs, row) -> new CuratedUnlinked(rs.getString("osm_ref"), rs.getString("file_title"), rs.getString("note")))
        .list();
  }
}
