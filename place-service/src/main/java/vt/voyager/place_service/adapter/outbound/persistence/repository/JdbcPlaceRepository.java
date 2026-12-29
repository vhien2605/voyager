package vt.voyager.place_service.adapter.outbound.persistence.repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.place_service.domain.aggregate.Place;
import vt.voyager.place_service.domain.criteria.PlaceSearchCriteria;
import vt.voyager.place_service.domain.repository.PlaceRepository;
import vt.voyager.place_service.domain.value.Coordinates;
import vt.voyager.place_service.domain.value.DataSource;
import vt.voyager.place_service.domain.value.OpeningHours;
import vt.voyager.place_service.domain.value.OpeningPeriod;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.PlacePage;
import vt.voyager.place_service.domain.value.PlacePhoto;
import vt.voyager.place_service.domain.value.ProviderReference;
import vt.voyager.place_service.domain.value.RatingSummary;
import vt.voyager.place_service.domain.value.Region;
import vt.voyager.place_service.domain.value.PlaceSummary;
import vt.voyager.place_service.domain.value.TicketPrice;

@Repository
public class JdbcPlaceRepository implements PlaceRepository {
  /** Vùng của Place p (ADR-009); dùng chung cho danh sách và chi tiết. */
  private static final String REGION_COLUMNS =
      " p.province_code, pr.name as province_name, p.destination_code, d.name as destination_name";

  private static final String REGION_JOINS =
      " join provinces pr on pr.code = p.province_code"
          + " left join destinations d on d.code = p.destination_code";

  /** Nguồn khác SEED của Place p, theo chữ cái (ADR-013). */
  private static final String DATA_SOURCES =
      " array(select distinct s.source from place_field_sources s where s.place_id = p.id"
          + " order by 1) as data_sources";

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
    // Chỉ ảnh đã lưu xong mới hiện; REMOVED ẩn ngay cả khi file chưa xoá (RULE-17).
    var photos =
        jdbc.sql(
                "select id, position, source, source_page_url, author, license, license_url,"
                    + " thumb_key, display_key from place_photos"
                    + " where place_id = ? and status = 'STORED' order by position")
            .param(key)
            .query(
                (rs, n) ->
                    new PlacePhoto(
                        rs.getObject("id", UUID.class),
                        rs.getInt("position"),
                        rs.getString("source"),
                        rs.getString("source_page_url"),
                        rs.getString("author"),
                        rs.getString("license"),
                        rs.getString("license_url"),
                        rs.getString("thumb_key"),
                        rs.getString("display_key")))
            .list();
    var references =
        jdbc.sql("select provider, external_id from place_provider_refs where place_id = ?")
            .param(key)
            .query((rs, n) -> new ProviderReference(rs.getString(1), rs.getString(2)))
            .list();
    return jdbc.sql(
            "select p.id, p.name, p.description, p.address, p.website, p.latitude, p.longitude,"
                + DATA_SOURCES
                + ","
                + " p.ticket_price_min_vnd, p.ticket_price_max_vnd, p.ticket_note,"
                + " p.suggested_duration_minutes, p.data_updated_on,"
                + REGION_COLUMNS
                + " from places p"
                + REGION_JOINS
                + " where p.id = ?")
        .param(key)
        .query((rs, n) -> place(rs, categories, periods, photos, references))
        .optional();
  }

  @Override
  public PlacePage search(PlaceSearchCriteria criteria, LocalDateTime openAt) {
    // Điều kiện được ghép theo criteria; mọi giá trị đều là tham số bind (03-design.md).
    var where =
        new StringBuilder(
            " from places p"
                + REGION_JOINS
                + " left join place_ratings rt on rt.place_id = p.id where true");
    var params = new java.util.LinkedHashMap<String, Object>();
    String order = " order by p.name_key, p.id";
    if (criteria.query() != null) {
      where.append(" and p.name_key like '%' || like_literal(fold_text(:q)) || '%' escape '\\'");
      params.put("q", criteria.query());
      order = " order by similarity(p.name_key, fold_text(:q)) desc, p.name_key, p.id";
    }
    if (!criteria.categories().isEmpty()) {
      // Danh mục theo HOẶC (FR-002).
      where.append(
          " and exists (select 1 from place_category_links c"
              + " where c.place_id = p.id and c.category in (:categories))");
      params.put("categories", criteria.categories().stream().map(Enum::name).toList());
    }
    if (criteria.province() != null) {
      where.append(" and p.province_code = :province");
      params.put("province", criteria.province().value());
    }
    if (criteria.destination() != null) {
      where.append(" and p.destination_code = :destination");
      params.put("destination", criteria.destination().value());
    }
    if (openAt != null) {
      // RULE-02, cùng nghĩa với OpeningHours.isOpenAt: khoảng của hôm nay chứa t, hoặc khoảng
      // qua nửa đêm của hôm qua chưa tới giờ đóng. Mốc opens tính vào, mốc closes không tính.
      where.append(
          " and exists (select 1 from opening_periods o where o.place_id = p.id and ("
              + "(o.day_of_week = :dow and (o.all_day"
              + " or (o.opens < o.closes and :t >= o.opens and :t < o.closes)"
              + " or (o.closes < o.opens and :t >= o.opens)))"
              + " or (o.day_of_week = :prevDow and not o.all_day"
              + " and o.closes < o.opens and :t < o.closes)))");
      int dow = openAt.getDayOfWeek().getValue();
      params.put("dow", dow);
      params.put("prevDow", dow == 1 ? 7 : dow - 1);
      params.put("t", openAt.toLocalTime());
    }
    if (criteria.fromFourStars()) {
      // So với điểm đang hiện, không phải rank (D11).
      where.append(" and rt.shown_tenths >= 40");
    }
    if (criteria.byRating()) {
      // Bằng rank hoặc chưa có đánh giá thì giữ thứ tự cũ.
      order = order.replace(" order by ", " order by rt.rank desc nulls last, ");
    }
    var rows =
        jdbc.sql(
                "select p.id, p.name,"
                    + REGION_COLUMNS
                    + ","
                    + " array(select c.category from place_category_links c"
                    + " where c.place_id = p.id order by c.category) as categories,"
                    + " (select ph.thumb_key from place_photos ph where ph.place_id = p.id"
                    + " and ph.status = 'STORED' order by ph.position limit 1) as thumb_key,"
                    + DATA_SOURCES
                    + ","
                    + " rt.shown_tenths, rt.review_count,"
                    + " count(*) over () as total"
                    + where
                    + order
                    + " limit :size offset :offset")
            .params(params)
            .param("size", criteria.size())
            .param("offset", criteria.offset())
            .query(JdbcPlaceRepository::summaryRow)
            .list();
    if (rows.isEmpty()) {
      // Trang vượt cuối vẫn phải trả tổng đúng (FR-004, EC-009).
      long total = jdbc.sql("select count(*)" + where).params(params).query(Long.class).single();
      return new PlacePage(List.of(), total);
    }
    return new PlacePage(rows.stream().map(SummaryRow::summary).toList(), rows.getFirst().total());
  }

  private record SummaryRow(PlaceSummary summary, long total) {}

  private static SummaryRow summaryRow(ResultSet rs, int n) throws SQLException {
    var categories = new java.util.ArrayList<PlaceCategory>();
    for (Object code : (Object[]) rs.getArray("categories").getArray()) {
      categories.add(PlaceCategory.valueOf((String) code));
    }
    return new SummaryRow(
        new PlaceSummary(
            new PlaceId(rs.getObject("id", UUID.class)),
            rs.getString("name"),
            region(rs),
            categories,
            rs.getString("thumb_key"),
            dataSources(rs),
            rating(rs)),
        rs.getLong("total"));
  }

  private static RatingSummary rating(ResultSet rs) throws SQLException {
    Integer tenths = rs.getObject("shown_tenths", Integer.class);
    return tenths == null
        ? null
        : new RatingSummary(BigDecimal.valueOf(tenths, 1), rs.getInt("review_count"));
  }

  private static Place place(
      ResultSet rs,
      List<PlaceCategory> categories,
      List<OpeningPeriod> periods,
      List<PlacePhoto> photos,
      List<ProviderReference> references)
      throws SQLException {
    // numeric(9,6): đọc qua BigDecimal, pgjdbc không đổi thẳng sang Double.
    BigDecimal latitude = rs.getBigDecimal("latitude");
    BigDecimal longitude = rs.getBigDecimal("longitude");
    Integer minVnd = rs.getObject("ticket_price_min_vnd", Integer.class);
    return new Place(
        new PlaceId(rs.getObject("id", UUID.class)),
        rs.getString("name"),
        rs.getString("description"),
        region(rs),
        categories,
        rs.getString("address"),
        latitude == null ? null : new Coordinates(latitude.doubleValue(), longitude.doubleValue()),
        minVnd == null
            ? null
            : new TicketPrice(
                minVnd, rs.getInt("ticket_price_max_vnd"), rs.getString("ticket_note")),
        rs.getObject("suggested_duration_minutes", Integer.class),
        new OpeningHours(periods),
        rs.getObject("data_updated_on", java.time.LocalDate.class),
        photos,
        references,
        rs.getString("website"),
        dataSources(rs));
  }

  private static List<DataSource> dataSources(ResultSet rs) throws SQLException {
    var result = new java.util.ArrayList<DataSource>();
    for (Object code : (Object[]) rs.getArray("data_sources").getArray()) {
      result.add(DataSource.valueOf((String) code));
    }
    return result;
  }

  private static Region region(ResultSet rs) throws SQLException {
    return new Region(
        rs.getString("province_code"),
        rs.getString("province_name"),
        rs.getString("destination_code"),
        rs.getString("destination_name"));
  }

  private static OpeningPeriod period(ResultSet rs, int n) throws SQLException {
    var opens = rs.getObject("opens", java.time.LocalTime.class);
    var closes = rs.getObject("closes", java.time.LocalTime.class);
    return new OpeningPeriod(rs.getInt("day_of_week"), opens, closes, rs.getBoolean("all_day"));
  }
}
