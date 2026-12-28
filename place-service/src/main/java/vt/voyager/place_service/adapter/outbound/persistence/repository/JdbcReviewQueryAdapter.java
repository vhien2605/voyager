package vt.voyager.place_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.place_service.application.dto.ReviewCriteria;
import vt.voyager.place_service.application.dto.ReviewCursor;
import vt.voyager.place_service.application.dto.ReviewSlice;
import vt.voyager.place_service.application.dto.ReviewSort;
import vt.voyager.place_service.application.port.outbound.ReviewQueryPort;
import vt.voyager.place_service.domain.aggregate.Review;
import vt.voyager.place_service.domain.value.Criterion;
import vt.voyager.place_service.domain.value.UserId;

/** Trang đánh giá của một địa điểm, đọc theo con trỏ trên chỉ mục của từng cách xếp. */
@Repository
@RequiredArgsConstructor
public class JdbcReviewQueryAdapter implements ReviewQueryPort {
  private static final String COLUMNS =
      "id, place_id, author_id, criteria_set, comment, tags, visited_month, helpful_yes,"
          + " helpful_score, level, hidden, ai_allowed, ai_chosen_at, ai_notice_version, version,"
          + " created_at, edited_at, sorted_at";
  /** Một câu lệnh cho cả đánh giá và số sao, nên cả hai cùng một thời điểm. */
  private static final String SCORES =
      "(select array_agg(s.criterion || ':' || s.stars) from review_scores s"
          + " where s.review_id = page.id) as scores";

  private final JdbcClient jdbc;

  /** Câu lệnh và tham số; test đọc kế hoạch truy vấn của đúng câu này. */
  public record Statement(String sql, Map<String, Object> params) {}

  private record Found(Review review, ReviewCursor position) {}

  @Override
  public ReviewSlice page(ReviewCriteria criteria, Set<UserId> excluded) {
    var statement = statement(criteria, excluded);
    var found =
        jdbc.sql(statement.sql())
            .params(statement.params())
            .query((rs, n) -> found(rs, criteria.sort()))
            .list();
    boolean more = found.size() > criteria.size();
    var shown = more ? found.subList(0, criteria.size()) : found;
    return new ReviewSlice(
        shown.stream().map(Found::review).toList(), more ? shown.getLast().position() : null);
  }

  public static Statement statement(ReviewCriteria criteria, Set<UserId> excluded) {
    var params = new LinkedHashMap<String, Object>();
    params.put("place", criteria.placeId().value());
    // Thừa một dòng để biết còn trang sau.
    params.put("limit", criteria.size() + 1);
    var where = new StringBuilder("place_id = :place and not hidden");
    if (!excluded.isEmpty()) {
      where.append(" and author_id <> all(cast(:excluded as uuid[]))");
      params.put(
          "excluded", excluded.stream().map(it -> it.value().toString()).toArray(String[]::new));
    }
    if (criteria.level() != null) {
      where.append(" and level between :lowest and :highest");
      params.put("lowest", criteria.level().lowest());
      params.put("highest", criteria.level().highest());
    }
    if (criteria.tag() != null) {
      where.append(" and :tag = any(tags)");
      params.put("tag", criteria.tag().name());
    }
    if (criteria.photosOnly()) {
      // Ảnh hỏng không tính: người khác không thấy nó.
      where.append(
          " and exists (select 1 from review_photos ph where ph.review_id = reviews.id"
              + " and ph.status in ('PROCESSING', 'READY'))");
    }

    String key =
        switch (criteria.sort()) {
          case HELPFUL -> "helpful_score";
          case HIGHEST, LOWEST -> "level";
          case NEWEST -> null;
        };
    boolean ascending = criteria.sort() == ReviewSort.LOWEST;
    String order =
        (key == null ? "" : key + (ascending ? ", " : " desc, ")) + "sorted_at desc, id";
    String select = "select " + COLUMNS + " from reviews where " + where;
    String tail = " order by " + order + " limit :limit";

    var after = criteria.cursor();
    String rows;
    if (after == null) {
      rows = select + tail;
    } else {
      params.put("at", OffsetDateTime.ofInstant(after.sortedAt(), ZoneOffset.UTC));
      params.put("id", after.id());
      var ranges = new ArrayList<String>();
      String sameKey = "";
      if (key != null) {
        params.put("key", after.key());
        sameKey = key + " = :key and ";
        ranges.add(key + (ascending ? " > :key" : " < :key"));
      }
      // Chiều xếp lẫn lộn nên không so cả bộ được: mỗi khoảng là một đoạn liền của chỉ mục.
      ranges.add(sameKey + "sorted_at = :at and id > :id");
      ranges.add(sameKey + "sorted_at < :at");
      rows =
          ranges.stream()
                  .map(range -> "(" + select + " and " + range + tail + ")")
                  .collect(Collectors.joining(" union all "))
              + tail;
    }
    return new Statement(
        "select page.*, " + SCORES + " from (" + rows + ") page order by " + order, params);
  }

  private static Found found(ResultSet rs, ReviewSort sort) throws SQLException {
    var row = JdbcReviewRepository.row(rs, 0);
    var stars = new LinkedHashMap<Criterion, Integer>();
    for (String score : (String[]) rs.getArray("scores").getArray()) {
      var parts = score.split(":");
      stars.put(Criterion.valueOf(parts[0]), Integer.parseInt(parts[1]));
    }
    int key =
        switch (sort) {
          case HELPFUL -> rs.getInt("helpful_score");
          case HIGHEST, LOWEST -> rs.getInt("level");
          case NEWEST -> 0;
        };
    var sortedAt = rs.getObject("sorted_at", OffsetDateTime.class).toInstant();
    return new Found(
        row.review().apply(stars),
        new ReviewCursor(sort, key, sortedAt, rs.getObject("id", UUID.class)));
  }
}
