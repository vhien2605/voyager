package vt.voyager.place_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.place_service.domain.aggregate.Review;
import vt.voyager.place_service.domain.repository.ReviewRepository;
import vt.voyager.place_service.domain.value.AiChoice;
import vt.voyager.place_service.domain.value.CriteriaSet;
import vt.voyager.place_service.domain.value.Criterion;
import vt.voyager.place_service.domain.value.CriterionScores;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.ReviewComment;
import vt.voyager.place_service.domain.value.ReviewId;
import vt.voyager.place_service.domain.value.ReviewTag;
import vt.voyager.place_service.domain.value.ReviewTags;
import vt.voyager.place_service.domain.value.UserId;
import vt.voyager.place_service.domain.value.VisitMonth;

@Repository
@RequiredArgsConstructor
public class JdbcReviewRepository implements ReviewRepository {
  private static final String SELECT =
      "select id, place_id, author_id, criteria_set, comment, tags, visited_month, helpful_yes,"
          + " hidden, ai_allowed, ai_chosen_at, ai_notice_version, version, created_at, edited_at"
          + " from reviews";

  private final JdbcClient jdbc;

  @Override
  public Optional<Review> findById(ReviewId id) {
    return one(jdbc.sql(SELECT + " where id = ?").param(id.value()));
  }

  @Override
  public Optional<Review> findByPlaceAndAuthor(PlaceId placeId, UserId authorId) {
    return one(
        jdbc.sql(SELECT + " where place_id = ? and author_id = ?")
            .params(placeId.value(), authorId.value()));
  }

  @Override
  public Optional<Review> lock(ReviewId id) {
    LockTimeout.apply(jdbc);
    return one(jdbc.sql(SELECT + " where id = ? for update").param(id.value()));
  }

  @Override
  public List<Review> lockByAuthorOrVoter(UserId userId) {
    LockTimeout.apply(jdbc);
    return jdbc.sql(
            SELECT
                + " where author_id = :user or id in"
                + " (select review_id from review_helpful where voter_id = :user)"
                + " order by id for update")
        .param("user", userId.value())
        .query(JdbcReviewRepository::row)
        .list()
        .stream()
        .map(this::withStars)
        .toList();
  }

  @Override
  public void addHelpful(ReviewId id, int yes, int no) {
    jdbc.sql(
            "update reviews set helpful_yes = helpful_yes + ?, helpful_no = helpful_no + ?"
                + " where id = ?")
        .params(yes, no, id.value())
        .update();
  }

  @Override
  public void add(Review review) {
    bind(
            jdbc.sql(
                "insert into reviews (id, place_id, author_id, criteria_set, comment, tags,"
                    + " visited_month, level, hidden, ai_allowed, ai_chosen_at, ai_notice_version,"
                    + " version, created_at, edited_at) values (:id, :place, :author, :set, :comment,"
                    + " :tags, :month, :level, :hidden, :aiAllowed, :aiAt, :aiNotice, :version,"
                    + " :created, :edited)"),
            review)
        .param("place", review.placeId().value())
        .param("author", review.authorId().value())
        .param("created", at(review.createdAt()))
        .update();
    addScores(review);
  }

  @Override
  public void save(Review review) {
    bind(
            jdbc.sql(
                "update reviews set criteria_set = :set, comment = :comment, tags = :tags,"
                    + " visited_month = :month, level = :level, hidden = :hidden,"
                    + " ai_allowed = :aiAllowed, ai_chosen_at = :aiAt,"
                    + " ai_notice_version = :aiNotice, version = :version, edited_at = :edited"
                    + " where id = :id"),
            review)
        .update();
    jdbc.sql("delete from review_scores where review_id = ?").param(review.id().value()).update();
    addScores(review);
  }

  @Override
  public void delete(ReviewId id) {
    jdbc.sql("delete from reviews where id = ?").param(id.value()).update();
  }

  private static JdbcClient.StatementSpec bind(JdbcClient.StatementSpec sql, Review review) {
    var month = review.visitedMonth();
    return sql.param("id", review.id().value())
        .param("set", review.scores().set().name())
        .param("comment", review.comment().value())
        // Mảng Java đi thẳng tới driver thành text[]; List thì Spring tách thành nhiều tham số.
        .param("tags", review.tags().values().stream().map(Enum::name).toArray(String[]::new))
        .param("month", month == null ? null : month.value().toString())
        .param("level", review.scores().level())
        .param("hidden", review.hidden())
        .param("aiAllowed", review.aiChoice().allowed())
        .param("aiAt", at(review.aiChoice().chosenAt()))
        .param("aiNotice", review.aiChoice().noticeVersion())
        .param("version", review.version())
        .param("edited", at(review.editedAt()));
  }

  private void addScores(Review review) {
    review
        .scores()
        .stars()
        .forEach(
            (criterion, stars) ->
                jdbc.sql("insert into review_scores (review_id, criterion, stars) values (?, ?, ?)")
                    .params(review.id().value(), criterion.name(), stars)
                    .update());
  }

  /**
   * Đọc sao bằng câu lệnh riêng, sau khi dòng đánh giá đã đọc xong: ngoài giao dịch không giữ hai kết
   * nối, và sau {@code for update} thấy đúng số sao của bản vừa commit.
   */
  private Optional<Review> one(JdbcClient.StatementSpec select) {
    return select.query(JdbcReviewRepository::row).optional().map(this::withStars);
  }

  private Review withStars(Row row) {
    var stars = new LinkedHashMap<Criterion, Integer>();
    jdbc.sql("select criterion, stars from review_scores where review_id = ?")
        .param(row.id())
        .query(
            rs -> {
              stars.put(Criterion.valueOf(rs.getString(1)), rs.getInt(2));
            });
    return row.review().apply(stars);
  }

  /** Một dòng {@code reviews}, chờ số sao để thành Review. */
  record Row(UUID id, Function<Map<Criterion, Integer>, Review> review) {}

  static Row row(ResultSet rs, int number) throws SQLException {
    var id = rs.getObject("id", UUID.class);
    var placeId = new PlaceId(rs.getObject("place_id", UUID.class));
    var authorId = new UserId(rs.getObject("author_id", UUID.class));
    var set = CriteriaSet.valueOf(rs.getString("criteria_set"));
    var comment = new ReviewComment(rs.getString("comment"));
    var tags =
        new ReviewTags(
            Arrays.stream((String[]) rs.getArray("tags").getArray())
                .map(ReviewTag::valueOf)
                .toList());
    String month = rs.getString("visited_month");
    var visitedMonth = month == null ? null : new VisitMonth(YearMonth.parse(month));
    var aiChoice =
        new AiChoice(
            rs.getBoolean("ai_allowed"),
            rs.getInt("ai_notice_version"),
            instant(rs, "ai_chosen_at"));
    int helpfulYes = rs.getInt("helpful_yes");
    boolean hidden = rs.getBoolean("hidden");
    long version = rs.getLong("version");
    var createdAt = instant(rs, "created_at");
    var editedAt = instant(rs, "edited_at");
    return new Row(
        id,
        stars ->
            new Review(
                new ReviewId(id),
                placeId,
                authorId,
                new CriterionScores(set, stars),
                comment,
                tags,
                visitedMonth,
                aiChoice,
                helpfulYes,
                hidden,
                version,
                createdAt,
                editedAt));
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    var value = rs.getObject(column, OffsetDateTime.class);
    return value == null ? null : value.toInstant();
  }

  private static OffsetDateTime at(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }
}
