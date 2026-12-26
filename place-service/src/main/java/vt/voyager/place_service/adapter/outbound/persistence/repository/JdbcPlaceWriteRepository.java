package vt.voyager.place_service.adapter.outbound.persistence.repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.place_service.domain.repository.PlaceWriteRepository;
import vt.voyager.place_service.domain.value.Coordinates;
import vt.voyager.place_service.domain.value.DataSource;
import vt.voyager.place_service.domain.value.ExistingPlace;
import vt.voyager.place_service.domain.value.NearbyPlace;
import vt.voyager.place_service.domain.value.OpeningHours;
import vt.voyager.place_service.domain.value.OpeningPeriod;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.PlaceField;
import vt.voyager.place_service.domain.value.PlaceId;

/** Ghi danh mục khi gộp candidate (ADR-012, ADR-013); transaction do worker mở. */
@Repository
public class JdbcPlaceWriteRepository implements PlaceWriteRepository {
  /** Một độ vĩ ≈ 111,32 km; khung bao được nới một chút để không cắt mất điểm ở biên. */
  private static final double METERS_PER_DEGREE = 111_320d;

  private static final String NEARBY_COLUMNS =
      "p.id, p.name_key, p.origin, p.latitude, p.longitude,"
          + " (select r.external_id from place_provider_refs r where r.place_id = p.id"
          + " and r.provider = 'OSM') as osm_ref";

  private final JdbcClient jdbc;

  public JdbcPlaceWriteRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<NearbyPlace> findByRef(String provider, String externalId) {
    return jdbc.sql(
            "select "
                + NEARBY_COLUMNS
                + ", 0 as similarity from places p join place_provider_refs x on x.place_id = p.id"
                + " where x.provider = ? and x.external_id = ?")
        .params(provider, externalId)
        .query(JdbcPlaceWriteRepository::nearby)
        .optional();
  }

  @Override
  public List<NearbyPlace> seedsByNameKey(String province, String nameKey) {
    return jdbc.sql(
            "select "
                + NEARBY_COLUMNS
                + ", 1 as similarity from places p where p.origin = 'SEED' and p.province_code = ?"
                + " and p.name_key = ? order by p.id")
        .params(province, nameKey)
        .query(JdbcPlaceWriteRepository::nearby)
        .list();
  }

  @Override
  public List<NearbyPlace> nearby(
      String province, Coordinates at, double distanceM, String nameKey) {
    double dLat = distanceM / METERS_PER_DEGREE * 1.1;
    double dLon = dLat / Math.max(Math.cos(Math.toRadians(at.latitude())), 0.01);
    return jdbc.sql(
            "select "
                + NEARBY_COLUMNS
                + ", similarity(p.name_key, :nameKey) as similarity from places p"
                + " where p.province_code = :province"
                + " and p.latitude between :latMin and :latMax"
                + " and p.longitude between :lonMin and :lonMax order by p.id")
        .param("nameKey", nameKey)
        .param("province", province)
        .param("latMin", at.latitude() - dLat)
        .param("latMax", at.latitude() + dLat)
        .param("lonMin", at.longitude() - dLon)
        .param("lonMax", at.longitude() + dLon)
        .query(JdbcPlaceWriteRepository::nearby)
        .list();
  }

  private static NearbyPlace nearby(ResultSet rs, int n) throws SQLException {
    BigDecimal lat = rs.getBigDecimal("latitude");
    BigDecimal lon = rs.getBigDecimal("longitude");
    return new NearbyPlace(
        new PlaceId(rs.getObject("id", UUID.class)),
        rs.getString("name_key"),
        "SEED".equals(rs.getString("origin")),
        lat == null ? null : new Coordinates(lat.doubleValue(), lon.doubleValue()),
        rs.getString("osm_ref"),
        rs.getDouble("similarity"));
  }

  @Override
  public Optional<ExistingPlace> existing(PlaceId id) {
    UUID key = id.value();
    var sources =
        jdbc.sql("select field, source from place_field_sources where place_id = ?")
            .param(key)
            .query(
                (ResultSet rs) -> {
                  var result = new EnumMap<PlaceField, DataSource>(PlaceField.class);
                  while (rs.next()) {
                    result.put(
                        PlaceField.valueOf(rs.getString(1)), DataSource.valueOf(rs.getString(2)));
                  }
                  return result;
                });
    Set<String> providers =
        new HashSet<>(
            jdbc.sql("select provider from place_provider_refs where place_id = ?")
                .param(key)
                .query(String.class)
                .list());
    return jdbc.sql(
            "select p.description is not null as has_description,"
                + " p.address is not null as has_address,"
                + " p.latitude is not null as has_coordinates,"
                + " p.website is not null as has_website,"
                + " exists(select 1 from opening_periods o where o.place_id = p.id) as has_hours,"
                + " exists(select 1 from place_category_links c where c.place_id = p.id)"
                + " as has_categories from places p where p.id = ?")
        .param(key)
        .query(
            (rs, n) -> {
              var filled = EnumSet.of(PlaceField.NAME);
              add(filled, PlaceField.DESCRIPTION, rs.getBoolean("has_description"));
              add(filled, PlaceField.ADDRESS, rs.getBoolean("has_address"));
              add(filled, PlaceField.COORDINATES, rs.getBoolean("has_coordinates"));
              add(filled, PlaceField.WEBSITE, rs.getBoolean("has_website"));
              add(filled, PlaceField.OPENING_HOURS, rs.getBoolean("has_hours"));
              add(filled, PlaceField.CATEGORIES, rs.getBoolean("has_categories"));
              return new ExistingPlace(id, filled, sources, providers);
            })
        .optional();
  }

  private static void add(Set<PlaceField> fields, PlaceField field, boolean present) {
    if (present) {
      fields.add(field);
    }
  }

  @Override
  public void insertPlace(
      PlaceId id, String name, String province, String destination, LocalDate dataDate) {
    jdbc.sql(
            "insert into places (id, name, province_code, destination_code, origin,"
                + " data_updated_on) values (?, ?, ?, ?, 'INGEST', ?)")
        .params(id.value(), name, province, destination, dataDate)
        .update();
  }

  @Override
  public void updateName(PlaceId id, String name) {
    update("name = ?", id, name);
  }

  @Override
  public void updateAddress(PlaceId id, String address) {
    update("address = ?", id, address);
  }

  @Override
  public void updateWebsite(PlaceId id, String website) {
    update("website = ?", id, website);
  }

  @Override
  public void updateCoordinates(PlaceId id, Coordinates coordinates) {
    jdbc.sql(
            "update places set latitude = ?, longitude = ?, coordinates_source = 'OSM'"
                + " where id = ?")
        .params(scaled(coordinates.latitude()), scaled(coordinates.longitude()), id.value())
        .update();
  }

  private void update(String assignment, PlaceId id, String value) {
    jdbc.sql("update places set " + assignment + " where id = ?").params(value, id.value()).update();
  }

  private static BigDecimal scaled(double value) {
    return BigDecimal.valueOf(value).setScale(6, RoundingMode.HALF_UP);
  }

  @Override
  public void replaceCategories(PlaceId id, Set<PlaceCategory> categories) {
    jdbc.sql("delete from place_category_links where place_id = ?").param(id.value()).update();
    for (PlaceCategory category : categories) {
      jdbc.sql("insert into place_category_links (place_id, category) values (?, ?)")
          .params(id.value(), category.name())
          .update();
    }
  }

  @Override
  public void replaceOpeningHours(PlaceId id, OpeningHours hours) {
    jdbc.sql("delete from opening_periods where place_id = ?").param(id.value()).update();
    for (OpeningPeriod p : hours.periods()) {
      jdbc.sql(
              "insert into opening_periods (place_id, day_of_week, opens, closes, all_day)"
                  + " values (?, ?, ?, ?, ?)")
          .params(id.value(), p.dayOfWeek(), p.opens(), p.closes(), p.allDay())
          .update();
    }
  }

  @Override
  public void addReference(PlaceId id, String provider, String externalId) {
    jdbc.sql(
            "insert into place_provider_refs (place_id, provider, external_id) values (?, ?, ?)")
        .params(id.value(), provider, externalId)
        .update();
  }

  @Override
  public void setSources(PlaceId id, Set<PlaceField> fields, DataSource source) {
    for (PlaceField field : fields) {
      jdbc.sql(
              "insert into place_field_sources (place_id, field, source) values (?, ?, ?)"
                  + " on conflict (place_id, field) do update set source = excluded.source")
          .params(id.value(), field.name(), source.name())
          .update();
    }
  }

  @Override
  public void touch(PlaceId id) {
    jdbc.sql("update places set updated_at = now() where id = ?").param(id.value()).update();
  }
}
