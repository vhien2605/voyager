package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import vt.voyager.place_service.domain.value.PlaceCategory;

/** TC-014, FR-015: tab Đánh giá ở hồ sơ. */
class AuthorReviewsIntegrationTest extends ReviewTestSupport {

  record Seed(String id, UUID place, int level, Instant at) {}

  private Seed seed(Member author, int level, Instant at) {
    var place = place(PlaceCategory.HOTEL);
    var id = UUID.randomUUID();
    jdbc.update(
        "insert into reviews (id, place_id, author_id, criteria_set, comment, tags, level,"
            + " ai_allowed, ai_chosen_at, ai_notice_version, version, created_at)"
            + " values (?, ?, ?, 'HOTEL', 'Chỗ này đáng đi một lần', '{}', ?, true, now(), 1, 0, ?)",
        id, place, author.id(), level, at.atOffset(ZoneOffset.UTC));
    for (var criterion : List.of("LOCATION", "ROOM", "SERVICE", "VALUE")) {
      jdbc.update(
          "insert into review_scores (review_id, criterion, stars) values (?, ?, ?)",
          id, criterion, level / 20);
    }
    return new Seed(id.toString(), place, level, at);
  }

  private String path(Member author, String more) {
    return "/api/reviews?authorId=" + author.id() + more;
  }

  private JsonNode page(Member viewer, String path) {
    var response = call("GET", path, viewer.token());
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return body(response);
  }

  @Test
  void haiCachXepKeoHetKemDiaDiem() {
    var author = member();
    USERS.name(author.id(), "Minh Anh");
    var base = Instant.parse("2026-01-01T00:00:00Z");
    var seeds = new ArrayList<Seed>();
    for (int i = 0; i < 25; i++) {
      seeds.add(seed(author, new int[] {40, 60, 80, 100}[i % 4], base.plus(i / 3, ChronoUnit.HOURS)));
    }
    var hidden = seed(author, 100, base);
    jdbc.update("update reviews set hidden = true where id = ?::uuid", hidden.id());
    Comparator<Seed> newest =
        Comparator.comparing(Seed::at).reversed().thenComparing(Seed::id);
    Comparator<Seed> highest = Comparator.<Seed>comparingInt(s -> -s.level()).thenComparing(newest);
    var viewer = member();

    for (var sort : List.of("NEWEST", "HIGHEST")) {
      var page = page(viewer, path(author, "&sort=" + sort));
      assertThat(page.path("items").size()).isEqualTo(10);
      var all = new ArrayList<String>();
      while (true) {
        page.path("items").forEach(i -> all.add(i.path("id").asString()));
        if (page.path("nextCursor").isNull()) {
          break;
        }
        page =
            page(
                viewer,
                path(author, "&sort=" + sort + "&cursor=" + page.path("nextCursor").asString()));
      }
      assertThat(all)
          .as(sort)
          .containsExactlyElementsOf(
              seeds.stream()
                  .sorted(sort.equals("NEWEST") ? newest : highest)
                  .map(Seed::id)
                  .toList());
    }
    assertThat(page(viewer, path(author, "&size=3")).path("items").size()).isEqualTo(3);
  }

  @Test
  void moiDongCoTacGiaDiaDiemVaLuaChonCuaMinh() {
    var author = member();
    USERS.name(author.id(), "Minh Anh");
    var seed = seed(author, 80, Instant.parse("2026-01-01T00:00:00Z"));
    jdbc.update(
        "insert into place_photos select (jsonb_populate_record(null::place_photos, to_jsonb(p)"
            + " || jsonb_build_object('id', gen_random_uuid(), 'place_id', ?::uuid, 'position', 0,"
            + " 'status', 'STORED', 'thumb_key', 'thu/anh.jpg', 'display_key', 'lon/anh.jpg'))).*"
            + " from place_photos p limit 1",
        seed.place());
    for (String status : new String[] {"READY", "FAILED"}) {
      jdbc.update(
          "insert into review_photos (id, owner_id, review_id, position, status, object_key,"
              + " asset_id, created_at, processing_at)"
              + " values (gen_random_uuid(), ?, ?::uuid, 0, ?, 'review/thu', gen_random_uuid(),"
              + " now(), now())",
          author.id(), seed.id().toString(), status);
    }
    var viewer = member();
    vote(viewer, seed.id(), "YES");

    var row = page(viewer, path(author, "")).path("items").get(0);

    assertThat(row.propertyNames())
        .containsExactlyInAnyOrder(
            "id", "version", "author", "scores", "comment", "tags", "visitedMonth", "photos",
            "helpfulCount", "createdAt", "editedAt", "myVote", "place");
    assertThat(row.path("myVote").asString()).isEqualTo("YES");
    assertThat(row.path("photos").size()).isEqualTo(1);
    assertThat(row.path("photos").get(0).path("url480").asString()).contains("/voyager-chat/");
    assertThat(row.path("author").path("displayName").asString()).isEqualTo("Minh Anh");
    var expected =
        jdbc.queryForMap(
            "select pr.code as province, pr.name as province_name, d.code as destination,"
                + " d.name as destination_name from places p join provinces pr on"
                + " pr.code = p.province_code left join destinations d on"
                + " d.code = p.destination_code where p.id = ?",
            seed.place());
    var place = row.path("place");
    assertThat(place.propertyNames())
        .containsExactlyInAnyOrder(
            "id", "name", "province", "destination", "categories", "thumbnailUrl");
    assertThat(place.path("id").asString()).isEqualTo(seed.place().toString());
    assertThat(place.path("name").asString()).isEqualTo("Nơi thử");
    assertThat(place.path("province").path("code").asString()).isEqualTo(expected.get("province"));
    assertThat(place.path("province").path("label").asString())
        .isEqualTo(expected.get("province_name"));
    assertThat(place.path("destination").path("code").asString(null))
        .isEqualTo(expected.get("destination"));
    assertThat(place.path("categories").valueStream().map(JsonNode::asString))
        .containsExactly("HOTEL");
    assertThat(place.path("thumbnailUrl").asString()).endsWith("/voyager-places/thu/anh.jpg");
  }

  @Test
  void quyenXemHoiMoiLanVaKhongLoLyDo() {
    var author = member();
    seed(author, 80, Instant.parse("2026-01-01T00:00:00Z"));
    var viewer = member();
    int asked = USERS.accessCalls.get();

    page(viewer, path(author, ""));
    USERS.close(author.id());
    assertThat(outcome(call("GET", path(author, ""), viewer.token())))
        .isEqualTo("404 PROFILE_UNAVAILABLE");
    USERS.open(author.id());
    page(viewer, path(author, ""));
    assertThat(USERS.accessCalls).hasValue(asked + 3);

    USERS.lock(author.id());
    assertThat(outcome(call("GET", path(author, ""), viewer.token())))
        .isEqualTo("404 PROFILE_UNAVAILABLE");
    USERS.down = true;
    assertThat(outcome(call("GET", path(author, ""), viewer.token())))
        .isEqualTo("503 DEPENDENCY_UNAVAILABLE");
    USERS.down = false;
    USERS.delayMillis = 3000;
    assertThat(outcome(call("GET", path(author, ""), viewer.token())))
        .isEqualTo("503 DEPENDENCY_UNAVAILABLE");
  }

  @Test
  void thamSoSaiThi400KhachThi401() {
    var author = member();
    var viewer = member();
    for (var more :
        List.of(
            "&placeId=" + UUID.randomUUID(), "&sort=HELPFUL", "&sort=LOWEST", "&level=POSITIVE",
            "&size=21", "&cursor=hong")) {
      assertThat(outcome(call("GET", path(author, more), viewer.token())))
          .as(more)
          .isEqualTo("400 VALIDATION_FAILED");
    }
    assertThat(outcome(call("GET", "/api/reviews?authorId=abc", viewer.token())))
        .isEqualTo("400 VALIDATION_FAILED");
    assertThat(outcome(call("GET", path(author, ""), null))).isEqualTo("401 UNAUTHENTICATED");
    assertThat(page(viewer, path(author, "")).path("items").isEmpty()).isTrue();
  }
}
