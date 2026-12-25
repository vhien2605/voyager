package vt.voyager.place_service.adapter.outbound.persistence.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.place_service.domain.aggregate.Place;
import vt.voyager.place_service.domain.repository.PlaceRepository;
import vt.voyager.place_service.domain.value.Area;
import vt.voyager.place_service.domain.value.Coordinates;
import vt.voyager.place_service.domain.value.OpeningHours;
import vt.voyager.place_service.domain.value.OpeningPeriod;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.TicketPrice;

@Repository
public class JdbcPlaceRepository implements PlaceRepository {
  private final JdbcClient jdbc;

  public JdbcPlaceRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<Place> findById(PlaceId id) {
    UUID key = id.value();
    var categories =
        jdbc.sql("select category from place_category_links where place_id = ?")
            .param(key)
            .query((rs, n) -> PlaceCategory.valueOf(rs.getString(1)))
            .list();
    if (categories.isEmpty()) {
      // Place không có danh mục không thể có (schema + seed); coi như không tồn tại.
      return Optional.empty();
    }
    var periods =
        jdbc.sql(
                "select day_of_week, opens, closes, all_day from opening_periods where place_id = ?")
            .param(key)
            .query(JdbcPlaceRepository::period)
            .list();
    return jdbc.sql(
            "select id, name, description, area, address, latitude, longitude,"
                + " ticket_price_min_vnd, ticket_price_max_vnd, ticket_note,"
                + " suggested_duration_minutes, data_updated_on from places where id = ?")
        .param(key)
        .query((rs, n) -> place(rs, categories, periods))
        .optional();
  }

  private static Place place(ResultSet rs, List<PlaceCategory> categories, List<OpeningPeriod> periods)
      throws SQLException {
    // numeric(9,6): đọc qua BigDecimal, pgjdbc không đổi thẳng sang Double.
    BigDecimal latitude = rs.getBigDecimal("latitude");
    BigDecimal longitude = rs.getBigDecimal("longitude");
    Integer minVnd = rs.getObject("ticket_price_min_vnd", Integer.class);
    return new Place(
        new PlaceId(rs.getObject("id", UUID.class)),
        rs.getString("name"),
        rs.getString("description"),
        Area.valueOf(rs.getString("area")),
        categories,
        rs.getString("address"),
        latitude == null ? null : new Coordinates(latitude.doubleValue(), longitude.doubleValue()),
        minVnd == null
            ? null
            : new TicketPrice(
                minVnd, rs.getInt("ticket_price_max_vnd"), rs.getString("ticket_note")),
        rs.getObject("suggested_duration_minutes", Integer.class),
        new OpeningHours(periods),
        rs.getObject("data_updated_on", java.time.LocalDate.class));
  }

  private static OpeningPeriod period(ResultSet rs, int n) throws SQLException {
    var opens = rs.getObject("opens", java.time.LocalTime.class);
    var closes = rs.getObject("closes", java.time.LocalTime.class);
    return new OpeningPeriod(rs.getInt("day_of_week"), opens, closes, rs.getBoolean("all_day"));
  }
}
