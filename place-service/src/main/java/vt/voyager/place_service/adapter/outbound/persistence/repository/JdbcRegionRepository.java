package vt.voyager.place_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.place_service.domain.repository.RegionRepository;
import vt.voyager.place_service.domain.value.Destination;
import vt.voyager.place_service.domain.value.IngestTarget;
import vt.voyager.place_service.domain.value.DestinationCode;
import vt.voyager.place_service.domain.value.Province;
import vt.voyager.place_service.domain.value.ProvinceCode;

@Repository
public class JdbcRegionRepository implements RegionRepository {
  private final JdbcClient jdbc;

  public JdbcRegionRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<Province> findProvince(ProvinceCode code) {
    return jdbc.sql("select code, name, osm_relation_id from provinces where code = ?")
        .param(code.value())
        .query(JdbcRegionRepository::province)
        .optional();
  }

  @Override
  public Optional<Destination> findDestination(DestinationCode code) {
    return jdbc.sql(
            "select code, name, province_code, osm_relation_ids from destinations where code = ?")
        .param(code.value())
        .query(JdbcRegionRepository::destination)
        .optional();
  }

  @Override
  public List<Province> provinces() {
    return jdbc.sql("select code, name, osm_relation_id from provinces order by admin_code")
        .query(JdbcRegionRepository::province)
        .list();
  }

  @Override
  public List<Province> provincesWithPlaces() {
    return jdbc.sql(
            "select pr.code, pr.name, pr.osm_relation_id from provinces pr"
                + " where exists (select 1 from places p where p.province_code = pr.code)"
                + " order by pr.admin_code")
        .query(JdbcRegionRepository::province)
        .list();
  }

  @Override
  public List<Destination> destinationsOf(List<ProvinceCode> provinces) {
    if (provinces.isEmpty()) {
      return List.of();
    }
    return jdbc.sql(
            "select d.code, d.name, d.province_code, d.osm_relation_ids from destinations d"
                + " join provinces pr on pr.code = d.province_code"
                + " where d.province_code in (:provinces) order by pr.admin_code, d.name, d.code")
        .param("provinces", provinces.stream().map(ProvinceCode::value).toList())
        .query(JdbcRegionRepository::destination)
        .list();
  }

  @Override
  public Optional<IngestTarget> ingestTarget(String province) {
    Optional<Long> relation =
        jdbc.sql("select osm_relation_id from provinces where code = ? and osm_relation_id is not null")
            .param(province)
            .query(Long.class)
            .optional();
    if (relation.isEmpty()) {
      return Optional.empty();
    }
    var destinations = new java.util.LinkedHashMap<String, List<Long>>();
    for (Destination d : destinationsOf(List.of(new ProvinceCode(province)))) {
      destinations.put(d.code().value(), d.osmRelationIds());
    }
    return Optional.of(new IngestTarget(province, relation.get(), destinations));
  }

  private static Province province(ResultSet rs, int n) throws SQLException {
    return new Province(
        new ProvinceCode(rs.getString("code")),
        rs.getString("name"),
        rs.getObject("osm_relation_id", Long.class));
  }

  private static Destination destination(ResultSet rs, int n) throws SQLException {
    Long[] ids = (Long[]) rs.getArray("osm_relation_ids").getArray();
    return new Destination(
        new DestinationCode(rs.getString("code")),
        rs.getString("name"),
        new ProvinceCode(rs.getString("province_code")),
        Arrays.asList(ids));
  }
}
