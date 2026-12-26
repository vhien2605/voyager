package vt.voyager.place_service.adapter.outbound.persistence.repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.place_service.domain.repository.IngestCandidateRepository;
import vt.voyager.place_service.domain.value.CandidateOutcome;
import vt.voyager.place_service.domain.value.CandidatePage;
import vt.voyager.place_service.domain.value.CandidatePair;
import vt.voyager.place_service.domain.value.CandidateReport;
import vt.voyager.place_service.domain.value.Coordinates;
import vt.voyager.place_service.domain.value.CommonsCategoryName;
import vt.voyager.place_service.domain.value.CommonsFileName;
import vt.voyager.place_service.domain.value.IngestCandidate;
import vt.voyager.place_service.domain.value.OsmRef;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.StoredCandidate;

/** Bảng {@code ingest_candidates}; {@code name_key} do DB tính bằng {@code fold_text}. */
@Repository
public class JdbcIngestCandidateRepository implements IngestCandidateRepository {
  private final JdbcClient jdbc;
  private final JdbcTemplate template;

  public JdbcIngestCandidateRepository(JdbcClient jdbc, JdbcTemplate template) {
    this.jdbc = jdbc;
    this.template = template;
  }

  @Override
  public void deleteAll(UUID runId) {
    jdbc.sql("delete from ingest_candidates where run_id = ?").param(runId).update();
  }

  @Override
  public void insertBatch(UUID runId, List<IngestCandidate> candidates) {
    template.batchUpdate(
        "insert into ingest_candidates (run_id, osm_ref, name, categories, latitude, longitude,"
            + " address, opening_hours_raw, website, wikidata, destination_code, commons_file,"
            + " commons_category) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict do nothing",
        candidates,
        candidates.size(),
        (ps, c) -> {
          ps.setObject(1, runId);
          ps.setString(2, c.osmRef().toString());
          ps.setString(3, c.name());
          ps.setArray(
              4,
              ps.getConnection()
                  .createArrayOf("text", c.categories().stream().map(Enum::name).sorted().toArray()));
          ps.setBigDecimal(5, scaled(c.coordinates().latitude()));
          ps.setBigDecimal(6, scaled(c.coordinates().longitude()));
          ps.setString(7, c.address());
          ps.setString(8, c.openingHoursRaw());
          ps.setString(9, c.website());
          ps.setString(10, c.wikidata());
          ps.setString(11, c.destinationCode());
          ps.setString(12, c.commonsFile() == null ? null : c.commonsFile().title());
          ps.setString(13, c.commonsCategory() == null ? null : c.commonsCategory().title());
        });
  }

  private static BigDecimal scaled(double value) {
    return BigDecimal.valueOf(value).setScale(6, RoundingMode.HALF_UP);
  }

  @Override
  public List<CandidatePair> sameNamePairs(UUID runId) {
    return jdbc.sql(
            "select a.osm_ref as a_ref, a.latitude as a_lat, a.longitude as a_lon,"
                + " b.osm_ref as b_ref, b.latitude as b_lat, b.longitude as b_lon"
                + " from ingest_candidates a join ingest_candidates b"
                + " on b.run_id = a.run_id and b.name_key = a.name_key and b.osm_ref > a.osm_ref"
                + " where a.run_id = ? order by a.osm_ref, b.osm_ref")
        .param(runId)
        .query(
            (rs, n) ->
                new CandidatePair(
                    rs.getString("a_ref"),
                    coordinates(rs, "a_lat", "a_lon"),
                    rs.getString("b_ref"),
                    coordinates(rs, "b_lat", "b_lon")))
        .list();
  }

  @Override
  public List<StoredCandidate> nextUnprocessed(UUID runId, int limit) {
    return jdbc.sql(
            "select osm_ref, name, name_key, categories, latitude, longitude, address,"
                + " opening_hours_raw, website, wikidata, destination_code, commons_file, commons_category"
                + " from ingest_candidates"
                + " where run_id = ? and outcome is null order by osm_ref limit ?")
        .params(runId, limit)
        .query(
            (rs, n) ->
                new StoredCandidate(
                    new IngestCandidate(
                        OsmRef.parse(rs.getString("osm_ref")),
                        rs.getString("name"),
                        Set.copyOf(categories(rs)),
                        coordinates(rs, "latitude", "longitude"),
                        rs.getString("address"),
                        rs.getString("opening_hours_raw"),
                        rs.getString("website"),
                        rs.getString("wikidata"),
                        rs.getString("destination_code"),
                        rs.getString("commons_file") == null
                            ? null
                            : new CommonsFileName(rs.getString("commons_file")),
                        rs.getString("commons_category") == null
                            ? null
                            : new CommonsCategoryName(rs.getString("commons_category"))),
                    rs.getString("name_key")))
        .list();
  }

  @Override
  public void markOutcome(
      UUID runId,
      String osmRef,
      CandidateOutcome outcome,
      String reason,
      PlaceId placeId,
      List<PlaceId> matches,
      String error) {
    jdbc.sql(
            "update ingest_candidates set outcome = ?, reason = ?, place_id = ?,"
                + " matches = cast(? as uuid[]), error = ? where run_id = ? and osm_ref = ?")
        .params(
            outcome.name(),
            reason,
            placeId == null ? null : placeId.value(),
            "{" + String.join(",", matches.stream().map(PlaceId::toString).toList()) + "}",
            error,
            runId,
            osmRef)
        .update();
  }

  @Override
  public Map<CandidateOutcome, Long> countOutcomes(UUID runId) {
    return jdbc.sql(
            "select outcome, count(*) from ingest_candidates where run_id = ?"
                + " and outcome is not null group by outcome")
        .param(runId)
        .query(
            (ResultSet rs) -> {
              var result = new EnumMap<CandidateOutcome, Long>(CandidateOutcome.class);
              while (rs.next()) {
                result.put(CandidateOutcome.valueOf(rs.getString(1)), rs.getLong(2));
              }
              return result;
            });
  }

  @Override
  public CandidatePage findByOutcome(UUID runId, CandidateOutcome outcome, int page, int size) {
    long total =
        jdbc.sql("select count(*) from ingest_candidates where run_id = ? and outcome = ?")
            .params(runId, outcome.name())
            .query(Long.class)
            .single();
    var items =
        jdbc.sql(
                "select osm_ref, name, categories, latitude, longitude, outcome, reason, place_id,"
                    + " matches from ingest_candidates where run_id = ? and outcome = ?"
                    + " order by osm_ref limit ? offset ?")
            .params(runId, outcome.name(), size, (long) page * size)
            .query(
                (rs, n) -> {
                  var matches = new ArrayList<PlaceId>();
                  for (Object id : (Object[]) rs.getArray("matches").getArray()) {
                    matches.add(new PlaceId((UUID) id));
                  }
                  UUID placeId = rs.getObject("place_id", UUID.class);
                  return new CandidateReport(
                      rs.getString("osm_ref"),
                      rs.getString("name"),
                      categories(rs),
                      coordinates(rs, "latitude", "longitude"),
                      CandidateOutcome.valueOf(rs.getString("outcome")),
                      rs.getString("reason"),
                      placeId == null ? null : new PlaceId(placeId),
                      matches);
                })
            .list();
    return new CandidatePage(items, page, size, total);
  }

  private static List<PlaceCategory> categories(ResultSet rs) throws SQLException {
    var result = new ArrayList<PlaceCategory>();
    for (Object code : (Object[]) rs.getArray("categories").getArray()) {
      result.add(PlaceCategory.valueOf((String) code));
    }
    return result;
  }

  private static Coordinates coordinates(ResultSet rs, String lat, String lon)
      throws SQLException {
    return new Coordinates(rs.getBigDecimal(lat).doubleValue(), rs.getBigDecimal(lon).doubleValue());
  }
}
