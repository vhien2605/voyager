package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import tools.jackson.databind.JsonNode;
import vt.voyager.place_service.adapter.outbound.persistence.repository.JdbcReviewQueryAdapter;
import vt.voyager.place_service.application.dto.ReviewCriteria;
import vt.voyager.place_service.application.dto.ReviewCursor;
import vt.voyager.place_service.application.dto.ReviewSort;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.UserId;

/** TC-005: bốn cách xếp, bộ lọc, con trỏ; danh sách mong đợi tính ngay trong test. */
class ReviewListIntegrationTest extends ReviewTestSupport {
  private static final Instant BASE = Instant.parse("2026-01-01T00:00:00Z");

  @Autowired NamedParameterJdbcTemplate named;

  record Seed(UUID id, int level, int yes, int no, Instant sortedAt, List<String> tags) {}

  private final List<Seed> seeds = new ArrayList<>();

  /** 60 đánh giá, cố ý trùng mức, trùng số Có và trùng giờ. */
  private UUID sixtyReviews() {
    var place = place(PlaceCategory.HOTEL);
    for (int i = 0; i < 60; i++) {
      var tags = new ArrayList<String>();
      if (i % 3 == 0) {
        tags.add("QUIET");
      }
      if (i % 4 == 0) {
        tags.add("FAMILY");
      }
      seed(place, new int[] {20, 40, 55, 60, 75, 80, 100}[i % 7], i % 5, i % 2,
          BASE.plus(i / 3, ChronoUnit.HOURS), tags);
    }
    return place;
  }

  private Seed seed(UUID place, int level, int yes, int no, Instant at, List<String> tags) {
    var seed = new Seed(UUID.randomUUID(), level, yes, no, at, tags);
    jdbc.update(
        "insert into reviews (id, place_id, author_id, criteria_set, comment, tags, level,"
            + " helpful_yes, helpful_no, ai_allowed, ai_chosen_at, ai_notice_version, version,"
            + " created_at) values (?, ?, ?, 'HOTEL', 'Chỗ này đáng đi một lần',"
            + " string_to_array(?, ','), ?, ?, ?, true, now(), 1, 0, ?)",
        seed.id(), place, UUID.randomUUID(), String.join(",", tags), level, yes, no,
        at.atOffset(ZoneOffset.UTC));
    int stars = level / 5;
    var criteria = List.of("LOCATION", "ROOM", "SERVICE", "VALUE");
    for (int i = 0; i < 4; i++) {
      jdbc.update(
          "insert into review_scores (review_id, criterion, stars) values (?, ?, ?)",
          seed.id(), criteria.get(i), stars / 4 + (i < stars % 4 ? 1 : 0));
    }
    seeds.add(seed);
    return seed;
  }

  private static Comparator<Seed> order(String sort) {
    Comparator<Seed> newest =
        Comparator.comparing(Seed::sortedAt).reversed().thenComparing(s -> s.id().toString());
    return switch (sort) {
      case "HELPFUL" ->
          Comparator.<Seed>comparingInt(s -> s.no() - s.yes()).thenComparing(newest);
      case "NEWEST" -> newest;
      case "HIGHEST" -> Comparator.<Seed>comparingInt(s -> -s.level()).thenComparing(newest);
      default -> Comparator.<Seed>comparingInt(Seed::level).thenComparing(newest);
    };
  }

  private List<String> expected(String sort, Predicate<Seed> filter) {
    return seeds.stream().filter(filter).sorted(order(sort)).map(s -> s.id().toString()).toList();
  }

  private JsonNode page(UUID place, String query) {
    var response = call("GET", "/api/places/" + place + "/reviews?" + query, null);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return body(response);
  }

  private static List<String> ids(JsonNode page) {
    return page.path("items").valueStream().map(i -> i.path("id").asString()).toList();
  }

  private List<String> scroll(UUID place, String query) {
    var all = new ArrayList<String>();
    var page = page(place, query);
    all.addAll(ids(page));
    while (!page.path("nextCursor").isNull()) {
      page = page(place, query + "&cursor=" + page.path("nextCursor").asString());
      assertThat(ids(page)).isNotEmpty();
      all.addAll(ids(page));
    }
    return all;
  }

  @Test
  void moiCachXepVaBoLocKeoHetDungThuTu() {
    var place = sixtyReviews();
    record Filter(String query, Predicate<Seed> keeps) {}
    var filters =
        List.of(
            new Filter("", s -> true),
            new Filter("&level=POSITIVE", s -> s.level() >= 80),
            new Filter("&level=NEUTRAL", s -> s.level() >= 60 && s.level() < 80),
            new Filter("&level=NEGATIVE", s -> s.level() < 60),
            new Filter("&tag=QUIET", s -> s.tags().contains("QUIET")),
            new Filter(
                "&tag=FAMILY&level=POSITIVE",
                s -> s.tags().contains("FAMILY") && s.level() >= 80),
            new Filter("&tag=SOLO", s -> false));
    for (var sort : List.of("HELPFUL", "NEWEST", "HIGHEST", "LOWEST")) {
      for (var filter : filters) {
        assertThat(scroll(place, "size=7&sort=" + sort + filter.query()))
            .as(sort + filter.query())
            .containsExactlyElementsOf(expected(sort, filter.keeps()));
      }
    }
  }

  @Test
  void macDinhHuuIchMuoiDongVaKhongCoTruongThua() {
    var place = sixtyReviews();

    var page = page(place, "");

    assertThat(ids(page)).containsExactlyElementsOf(expected("HELPFUL", s -> true).subList(0, 10));
    var first = page.path("items").get(0);
    assertThat(first.propertyNames())
        .containsExactlyInAnyOrder(
            "id", "version", "author", "scores", "comment", "tags", "visitedMonth", "photos",
            "helpfulCount", "createdAt", "editedAt");
    assertThat(first.path("photos").isEmpty()).isTrue();
    assertThat(first.path("scores").valueStream().map(s -> s.path("code").asString()))
        .containsExactly("LOCATION", "ROOM", "SERVICE", "VALUE");
    assertThat(page(place, "size=20").path("items").size()).isEqualTo(20);
  }

  @Test
  void coNguoiVietGiuaChungThiDanhGiaCuVanGapDungMotLan() {
    for (var sort : List.of("HELPFUL", "NEWEST", "HIGHEST", "LOWEST")) {
      seeds.clear();
      var place = sixtyReviews();
      var before = seeds.stream().map(s -> s.id().toString()).toList();
      var page = page(place, "size=7&sort=" + sort);
      var all = new ArrayList<>(ids(page));
      while (!page.path("nextCursor").isNull()) {
        seed(place, 60, 0, 0, Instant.now(), List.of());
        page = page(place, "size=7&sort=" + sort + "&cursor=" + page.path("nextCursor").asString());
        all.addAll(ids(page));
      }
      assertThat(all).as(sort).doesNotHaveDuplicates().containsAll(before);
    }
  }

  private void photo(UUID review, int position, String status) {
    jdbc.update(
        "insert into review_photos (id, owner_id, review_id, position, status, object_key,"
            + " created_at, processing_at) values (?, ?, ?, ?, ?, 'review/thu', now(), now())",
        UUID.randomUUID(), UUID.randomUUID(), review, position, status);
  }

  @Test
  void locCoAnhGiuDanhGiaCoAnhXongHoacDangXuLyDungThuTu() {
    var place = sixtyReviews();
    assertThat(ids(page(place, "photos=true"))).isEmpty();
    var shown = new java.util.HashSet<UUID>();
    for (int i = 0; i < seeds.size(); i++) {
      var id = seeds.get(i).id();
      if (i % 5 == 0) {
        photo(id, 0, "READY");
        photo(id, 1, "PROCESSING");
        shown.add(id);
      } else if (i % 7 == 0) {
        photo(id, 0, "FAILED");
      }
    }

    for (var sort : List.of("HELPFUL", "NEWEST", "HIGHEST", "LOWEST")) {
      assertThat(scroll(place, "size=5&photos=true&sort=" + sort))
          .as(sort)
          .containsExactlyElementsOf(expected(sort, s -> shown.contains(s.id())));
    }
    assertThat(ids(page(place, "photos=false"))).hasSize(10);
  }

  @Test
  void thamSoSaiThi400NoiLaThi404() {
    var place = sixtyReviews();
    var helpful = page(place, "").path("nextCursor").asString();
    for (var query :
        List.of(
            "sort=BEST", "level=GOOD", "photos=yes", "tag=quiet", "size=0", "size=21", "size=a",
            "cursor=hong", "cursor=", "page=2", "authorId=" + UUID.randomUUID(),
            "sort=NEWEST&cursor=" + helpful)) {
      var response = call("GET", "/api/places/" + place + "/reviews?" + query, null);
      assertThat(outcome(response)).as(query).isEqualTo("400 VALIDATION_FAILED");
    }
    var unknown = call("GET", "/api/places/" + UUID.randomUUID() + "/reviews", null);
    assertThat(outcome(unknown)).isEqualTo("404 PLACE_NOT_FOUND");
  }

  /** Kế hoạch truy vấn: không quét cả 10.000 dòng, kể cả ở trang nằm giữa. */
  @Test
  void muoiNghinDanhGiaDocBangChiMuc() {
    var place = place(PlaceCategory.HOTEL);
    // Số Có bằng 0 hết là trường hợp thật nhiều nhất và khó nhất cho Hữu ích nhất.
    jdbc.update(
        "insert into reviews (id, place_id, author_id, criteria_set, comment, tags, level,"
            + " ai_allowed, ai_chosen_at, ai_notice_version, version, created_at)"
            + " select gen_random_uuid(), ?, gen_random_uuid(), 'HOTEL', 'Chỗ này đáng đi', '{}',"
            + " 20 + (i % 17) * 5, true, now(), 1, 0, timestamptz '2025-01-01' + i * interval"
            + " '1 minute' from generate_series(1, 10000) i",
        place);
    jdbc.execute("analyze reviews");
    var middle =
        jdbc.queryForMap(
            "select id, level, sorted_at from reviews where place_id = ? and level = 60"
                + " order by sorted_at offset 200 limit 1",
            place);
    var at = ((java.sql.Timestamp) middle.get("sorted_at")).toInstant();

    for (var sort : ReviewSort.values()) {
      int key = sort == ReviewSort.HIGHEST || sort == ReviewSort.LOWEST ? 60 : 0;
      for (var cursor :
          new ReviewCursor[] {null, new ReviewCursor(sort, key, at, (UUID) middle.get("id"))}) {
        var statement =
            JdbcReviewQueryAdapter.statement(
                new ReviewCriteria(new PlaceId(place), sort, null, false, null, cursor, 10),
                Set.of(new UserId(UUID.randomUUID())));
        var plan =
            String.join(
                "\n",
                named.queryForList(
                    "explain (analyze, buffers) " + statement.sql(),
                    statement.params(),
                    String.class));
        System.out.println("EXPLAIN " + sort + (cursor == null ? " trang đầu\n" : " giữa\n") + plan);

        assertThat(plan)
            .contains("reviews_" + sort.name().toLowerCase())
            .doesNotContain("Seq Scan on reviews");
        // Số dòng mỗi nút đọc từ bảng reviews, kể cả dòng bị lọc bỏ.
        assertThat(rowsTouched(plan)).isLessThan(100);
      }
    }
  }

  /** Lọc có ảnh khi rất ít đánh giá có ảnh: đi từ bảng ảnh, không lần cả 10.000 đánh giá. */
  @Test
  void muoiNghinDanhGiaItAnhThiLocCoAnhKhongDocHet() {
    var place = place(PlaceCategory.HOTEL);
    jdbc.update(
        "insert into reviews (id, place_id, author_id, criteria_set, comment, tags, level,"
            + " ai_allowed, ai_chosen_at, ai_notice_version, version, created_at)"
            + " select gen_random_uuid(), ?, gen_random_uuid(), 'HOTEL', 'Chỗ này đáng đi', '{}',"
            + " 20 + (i % 17) * 5, true, now(), 1, 0, timestamptz '2025-01-01' + i * interval"
            + " '1 minute' from generate_series(1, 10000) i",
        place);
    jdbc.update(
        "insert into review_photos (id, owner_id, review_id, position, status, object_key,"
            + " created_at, processing_at) select gen_random_uuid(), author_id, id, 0, 'READY',"
            + " 'review/thu', now(), now() from reviews where place_id = ?"
            + " order by created_at limit 5",
        place);
    jdbc.execute("analyze reviews");
    jdbc.execute("analyze review_photos");

    for (var sort : ReviewSort.values()) {
      var statement =
          JdbcReviewQueryAdapter.statement(
              new ReviewCriteria(new PlaceId(place), sort, null, true, null, null, 10), Set.of());
      var plan =
          String.join(
              "\n",
              named.queryForList(
                  "explain (analyze, buffers) " + statement.sql(),
                  statement.params(),
                  String.class));
      System.out.println("EXPLAIN photos " + sort + "\n" + plan);

      assertThat(plan).doesNotContain("Seq Scan on reviews");
      assertThat(rowsTouched(plan)).isLessThan(100);
    }
  }

  private static double rowsTouched(String plan) {
    var lines = plan.lines().toList();
    double total = 0;
    for (int i = 0; i < lines.size(); i++) {
      var line = lines.get(i);
      if (line.contains("Scan") && line.contains("on reviews")) {
        var actual = java.util.regex.Pattern.compile("actual time=\\S+ rows=([0-9.]+) loops=(\\d+)");
        var found = actual.matcher(line);
        if (found.find()) {
          total += Double.parseDouble(found.group(1)) * Integer.parseInt(found.group(2));
        }
        for (int j = i + 1; j < lines.size() && !lines.get(j).contains("->"); j++) {
          var removed =
              java.util.regex.Pattern.compile("Rows Removed by Filter: (\\d+)")
                  .matcher(lines.get(j));
          if (removed.find()) {
            total += Double.parseDouble(removed.group(1));
          }
        }
      }
    }
    return total;
  }
}
