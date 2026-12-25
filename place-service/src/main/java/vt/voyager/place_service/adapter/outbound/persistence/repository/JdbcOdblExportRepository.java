package vt.voyager.place_service.adapter.outbound.persistence.repository;

import java.math.BigDecimal;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import vt.voyager.place_service.domain.repository.OdblExportRepository;
import vt.voyager.place_service.domain.value.Coordinates;
import vt.voyager.place_service.domain.value.OdblRecord;
import vt.voyager.place_service.domain.value.OpeningPeriod;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.PlaceField;
import vt.voyager.place_service.domain.value.PlaceId;

/** Truy vấn xuất ODbL (FR-013); đọc theo cursor, mỗi lần 500 dòng. */
@Repository
public class JdbcOdblExportRepository implements OdblExportRepository {
  private static final String SQL =
      """
      select p.id, r.external_id as osm_ref, p.name, p.address, p.latitude, p.longitude, p.website,
             (select array_agg(s.field) from place_field_sources s
               where s.place_id = p.id and s.source = 'OSM') as osm_fields,
             (select array_agg(c.category order by c.category) from place_category_links c
               where c.place_id = p.id) as categories,
             (select array_agg(o.day_of_week || '|' || coalesce(o.opens::text, '') || '|'
                               || coalesce(o.closes::text, '') || '|' || o.all_day
                               order by o.day_of_week, o.opens)
                from opening_periods o where o.place_id = p.id) as periods
        from places p
        join place_provider_refs r on r.place_id = p.id and r.provider = 'OSM'
       where exists (select 1 from place_field_sources s where s.place_id = p.id and s.source = 'OSM')
       order by p.id
      """;

  private final JdbcTemplate jdbc;

  public JdbcOdblExportRepository(DataSource dataSource) {
    this.jdbc = new JdbcTemplate(dataSource);
    this.jdbc.setFetchSize(500);
  }

  @Override
  public void forEachOsmRecord(Consumer<OdblRecord> sink) {
    jdbc.query(SQL, (ResultSet rs) -> sink.accept(record(rs)));
  }

  private static OdblRecord record(ResultSet rs) throws SQLException {
    Set<PlaceField> fields = EnumSet.noneOf(PlaceField.class);
    for (String field : strings(rs.getArray("osm_fields"))) {
      fields.add(PlaceField.valueOf(field));
    }
    BigDecimal lat = rs.getBigDecimal("latitude");
    BigDecimal lon = rs.getBigDecimal("longitude");
    List<PlaceCategory> categories = new ArrayList<>();
    for (String category : strings(rs.getArray("categories"))) {
      categories.add(PlaceCategory.valueOf(category));
    }
    List<OpeningPeriod> periods = new ArrayList<>();
    for (String period : strings(rs.getArray("periods"))) {
      String[] part = period.split("\\|", -1);
      boolean allDay = part[3].startsWith("t");
      periods.add(
          new OpeningPeriod(
              Integer.parseInt(part[0]),
              allDay ? null : LocalTime.parse(part[1]),
              allDay ? null : LocalTime.parse(part[2]),
              allDay));
    }
    return new OdblRecord(
        new PlaceId(rs.getObject("id", UUID.class)),
        rs.getString("osm_ref"),
        fields,
        rs.getString("name"),
        rs.getString("address"),
        lat == null || lon == null ? null : new Coordinates(lat.doubleValue(), lon.doubleValue()),
        periods,
        rs.getString("website"),
        categories);
  }

  private static List<String> strings(Array array) throws SQLException {
    if (array == null) {
      return List.of();
    }
    try {
      return List.of((String[]) array.getArray());
    } finally {
      array.free();
    }
  }
}
