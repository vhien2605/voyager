package vt.voyager.place_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.place_service.application.dto.AuthorReviewCriteria;
import vt.voyager.place_service.application.dto.ReviewCursor;
import vt.voyager.place_service.application.dto.ReviewSlice;
import vt.voyager.place_service.application.dto.ReviewSort;
import vt.voyager.place_service.application.dto.ReviewedPlace;
import vt.voyager.place_service.application.port.outbound.AuthorReviewQueryPort;
import vt.voyager.place_service.domain.aggregate.Review;
import vt.voyager.place_service.domain.value.Criterion;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.Region;

/**
 * Đánh giá của một người viết. Số dòng của một người bằng số nơi họ đã viết nên chỉ mục theo tác giả
 * là đủ cho cả hai cách xếp.
 */
@Repository
@RequiredArgsConstructor
public class JdbcAuthorReviewQueryAdapter implements AuthorReviewQueryPort {
  private final JdbcClient jdbc;

  private record Found(Review review, ReviewCursor position) {}

  @Override
  public ReviewSlice page(AuthorReviewCriteria criteria) {
    var params = new LinkedHashMap<String, Object>();
    params.put("author", criteria.authorId().value());
    // Thừa một dòng để biết còn trang sau.
    params.put("limit", criteria.size() + 1);
    boolean highest = criteria.sort() == ReviewSort.HIGHEST;
    String after = "";
    if (criteria.cursor() != null) {
      var cursor = criteria.cursor();
      params.put("at", OffsetDateTime.ofInstant(cursor.sortedAt(), ZoneOffset.UTC));
      params.put("id", cursor.id());
      after = "(sorted_at < :at or (sorted_at = :at and id > :id))";
      if (highest) {
        params.put("level", cursor.key());
        after = "(level < :level or (level = :level and " + after + "))";
      }
      after = " and " + after;
    }
    var found =
        jdbc.sql(
                "select r.*, (select array_agg(s.criterion || ':' || s.stars) from review_scores s"
                    + " where s.review_id = r.id) as scores from reviews r"
                    + " where author_id = :author and not hidden"
                    + after
                    + " order by "
                    + (highest ? "level desc, " : "")
                    + "sorted_at desc, id limit :limit")
            .params(params)
            .query((rs, n) -> found(rs, criteria.sort()))
            .list();
    boolean more = found.size() > criteria.size();
    var shown = more ? found.subList(0, criteria.size()) : found;
    return new ReviewSlice(
        shown.stream().map(Found::review).toList(), more ? shown.getLast().position() : null);
  }

  @Override
  public Map<PlaceId, ReviewedPlace> places(Collection<PlaceId> ids) {
    return jdbc
        .sql(
            "select p.id, p.name, p.province_code, pr.name as province_name, p.destination_code,"
                + " d.name as destination_name, array(select c.category from"
                + " place_category_links c where c.place_id = p.id order by c.category)"
                + " as categories, (select ph.thumb_key from place_photos ph"
                + " where ph.place_id = p.id and ph.status = 'STORED' order by ph.position limit 1)"
                + " as thumb_key from places p join provinces pr on pr.code = p.province_code"
                + " left join destinations d on d.code = p.destination_code where p.id = any(?)")
        .param(ids.stream().map(PlaceId::value).toArray(UUID[]::new))
        .query((rs, n) -> place(rs))
        .list()
        .stream()
        .collect(Collectors.toMap(ReviewedPlace::id, it -> it));
  }

  private static Found found(ResultSet rs, ReviewSort sort) throws SQLException {
    var row = JdbcReviewRepository.row(rs, 0);
    var stars = new LinkedHashMap<Criterion, Integer>();
    for (String score : (String[]) rs.getArray("scores").getArray()) {
      var parts = score.split(":");
      stars.put(Criterion.valueOf(parts[0]), Integer.parseInt(parts[1]));
    }
    int key = sort == ReviewSort.HIGHEST ? rs.getInt("level") : 0;
    var sortedAt = rs.getObject("sorted_at", OffsetDateTime.class).toInstant();
    return new Found(
        row.review().apply(stars),
        new ReviewCursor(sort, key, sortedAt, rs.getObject("id", UUID.class)));
  }

  private static ReviewedPlace place(ResultSet rs) throws SQLException {
    return new ReviewedPlace(
        new PlaceId(rs.getObject("id", UUID.class)),
        rs.getString("name"),
        new Region(
            rs.getString("province_code"),
            rs.getString("province_name"),
            rs.getString("destination_code"),
            rs.getString("destination_name")),
        Arrays.stream((Object[]) rs.getArray("categories").getArray())
            .map(it -> PlaceCategory.valueOf((String) it))
            .toList(),
        rs.getString("thumb_key"));
  }
}
