package vt.voyager.place_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.EnumMap;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.place_service.domain.aggregate.PlaceRating;
import vt.voyager.place_service.domain.repository.PlaceRatingRepository;
import vt.voyager.place_service.domain.value.Criterion;
import vt.voyager.place_service.domain.value.PlaceId;

@Repository
@RequiredArgsConstructor
public class JdbcPlaceRatingRepository implements PlaceRatingRepository {
  /** Một câu lệnh để tổng chung và tổng từng tiêu chí cùng một thời điểm. */
  private static final String SELECT =
      "select r.review_count, r.level_sum, c.criterion, c.score_count, c.star_sum"
          + " from place_ratings r left join place_criterion_ratings c on c.place_id = r.place_id"
          + " where r.place_id = ?";

  private final JdbcClient jdbc;

  @Override
  public PlaceRating find(PlaceId placeId) {
    ResultSetExtractor<PlaceRating> extractor = rs -> read(placeId, rs);
    return jdbc.sql(SELECT).param(placeId.value()).query(extractor);
  }

  @Override
  public PlaceRating lock(PlaceId placeId) {
    jdbc.sql("insert into place_ratings (place_id) values (?) on conflict do nothing")
        .param(placeId.value())
        .update();
    jdbc.sql("select 1 from place_ratings where place_id = ? for update")
        .param(placeId.value())
        .query(Integer.class)
        .single();
    // Đọc sau khi đã giữ khoá: READ COMMITTED thấy bản vừa commit của người đi trước.
    return find(placeId);
  }

  @Override
  public void save(PlaceRating rating) {
    var id = rating.placeId().value();
    jdbc.sql("update place_ratings set review_count = ?, level_sum = ? where place_id = ?")
        .params(rating.count(), rating.levelSum(), id)
        .update();
    jdbc.sql("delete from place_criterion_ratings where place_id = ?").param(id).update();
    rating
        .tallies()
        .forEach(
            (criterion, tally) ->
                jdbc.sql(
                        "insert into place_criterion_ratings (place_id, criterion, score_count,"
                            + " star_sum) values (?, ?, ?, ?)")
                    .params(id, criterion.name(), tally.count(), tally.starSum())
                    .update());
  }

  private static PlaceRating read(PlaceId placeId, ResultSet rs) throws SQLException {
    int count = 0;
    long levelSum = 0;
    var tallies = new EnumMap<Criterion, PlaceRating.Tally>(Criterion.class);
    while (rs.next()) {
      count = rs.getInt("review_count");
      levelSum = rs.getLong("level_sum");
      String criterion = rs.getString("criterion");
      if (criterion != null) {
        tallies.put(
            Criterion.valueOf(criterion),
            new PlaceRating.Tally(rs.getInt("score_count"), rs.getInt("star_sum")));
      }
    }
    return new PlaceRating(placeId, count, levelSum, tallies);
  }
}
