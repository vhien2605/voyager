package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static vt.voyager.place_service.domain.value.CriteriaSet.HOTEL;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import vt.voyager.place_service.domain.value.PlaceCategory;

/** TC-006, phần trang địa điểm: ai thấy đánh giá nào (D15 đến D17). */
class ReviewAccessIntegrationTest extends ReviewTestSupport {

  private String publish(Member author, UUID place) {
    var response = post(author, draft(place, HOTEL, 4));
    assertThat(response.statusCode()).isEqualTo(201);
    return body(response).path("id").asString();
  }

  private List<String> seen(UUID place, Member viewer) {
    var response =
        viewer == null
            ? call("GET", "/api/places/" + place + "/reviews", null)
            : call("GET", "/api/reviews?placeId=" + place, viewer.token());
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return body(response).path("items").valueStream().map(i -> i.path("id").asString()).toList();
  }

  private static Member moderator(String role) {
    var id = UUID.randomUUID();
    return new Member(id, token(id, KEY, List.of("USER", role), 3600));
  }

  @Test
  void maTranNguoiXem() {
    var place = place(PlaceCategory.HOTEL);
    var author = member();
    var hiddenAuthor = member();
    var normal = publish(author, place);
    var hidden = publish(hiddenAuthor, place);
    jdbc.update("update reviews set hidden = true where id = ?::uuid", hidden);

    var stranger = member();
    var blocker = member();
    var blocked = member();
    var moderator = moderator("MODERATOR");
    var admin = moderator("ADMIN");
    USERS.block(blocker.id(), author.id());
    USERS.block(author.id(), blocked.id());
    USERS.block(moderator.id(), author.id());
    USERS.block(author.id(), admin.id());

    var table = new LinkedHashMap<String, List<String>>();
    var expected = new LinkedHashMap<String, List<String>>();
    Object[][] rows = {
      {"khách", null, List.of(normal)},
      {"người lạ", stranger, List.of(normal)},
      {"chặn tác giả", blocker, List.of()},
      {"bị tác giả chặn", blocked, List.of()},
      {"tác giả", author, List.of()},
      {"tác giả bị ẩn", hiddenAuthor, List.of(normal)},
      {"moderator đang chặn", moderator, List.of(normal)},
      {"admin bị chặn", admin, List.of(normal)},
    };
    for (var row : rows) {
      table.put((String) row[0], seen(place, (Member) row[1]));
      expected.put((String) row[0], (List<String>) row[2]);
    }
    assertThat(table).isEqualTo(expected);

    // Đánh giá ẩn chỉ tác giả thấy, ở đường của riêng mình.
    assertThat(body(mine(hiddenAuthor, place)).path("review").path("id").asString())
        .isEqualTo(hidden);
    assertThat(body(mine(stranger, place)).path("review").isNull()).isTrue();
    // Chặn không đổi điểm và số đếm.
    assertThat(
            body(call("GET", "/api/places/" + place + "/rating", null)).path("count").asInt())
        .isEqualTo(2);
  }

  @Test
  void myVoteChiCoODuongThanhVienTenLayTuUserService() {
    var place = place(PlaceCategory.HOTEL);
    var author = member();
    USERS.name(author.id(), "Minh Anh");
    var posted = post(author, draft(place, HOTEL, 4));

    var expected =
        "{\"userId\":\"%s\",\"username\":\"u_%s\",\"displayName\":\"Minh Anh\","
            + "\"avatarUrl128\":\"/a/128\"}";
    JsonNode author128 =
        json.readTree(expected.formatted(author.id(), author.id().toString().substring(0, 8)));
    assertThat(body(posted).path("author")).isEqualTo(author128);
    assertThat(body(mine(author, place)).path("review").path("author")).isEqualTo(author128);
    var id = body(posted).path("id").asString();
    assertThat(body(put(author, id, edit(0, HOTEL, 5))).path("author")).isEqualTo(author128);

    var guest = body(call("GET", "/api/places/" + place + "/reviews", null)).path("items").get(0);
    assertThat(guest.path("author")).isEqualTo(author128);
    assertThat(guest.has("myVote")).isFalse();
    var member =
        body(call("GET", "/api/reviews?placeId=" + place, member().token())).path("items").get(0);
    assertThat(member.has("myVote")).isTrue();
    assertThat(member.path("myVote").isNull()).isTrue();
    assertThat(member.has("aiAllowed")).isFalse();
  }

  @Test
  void tokenHongHetHanSaiVaiTroBiThuHoi() {
    var place = place(PlaceCategory.HOTEL);
    var path = "/api/reviews?placeId=" + place;
    var user = UUID.randomUUID();

    assertThat(outcome(call("GET", path, null))).isEqualTo("401 UNAUTHENTICATED");
    assertThat(outcome(call("GET", path, "hong"))).isEqualTo("401 UNAUTHENTICATED");
    assertThat(outcome(call("GET", path, token(user, KEY, List.of("USER"), -100))))
        .isEqualTo("401 UNAUTHENTICATED");
    assertThat(outcome(call("GET", path, token(user, KEY, List.of(), 3600))))
        .isEqualTo("403 FORBIDDEN");
    var revoked = member();
    redis.opsForValue().set("revoked:user:" + revoked.id(), java.time.Instant.now().toString());
    assertThat(outcome(call("GET", path, revoked.token()))).isEqualTo("401 UNAUTHENTICATED");
    // Đường công khai không đọc token.
    assertThat(call("GET", "/api/places/" + place + "/reviews", "hong").statusCode())
        .isEqualTo(200);
    assertThat(outcome(call("GET", "/api/reviews", member().token())))
        .isEqualTo("400 VALIDATION_FAILED");
    assertThat(outcome(call("GET", "/api/reviews?placeId=" + UUID.randomUUID(), member().token())))
        .isEqualTo("404 PLACE_NOT_FOUND");
  }

  @Test
  void trangVanDuDongKhiBoNguoiChanNhau() {
    var place = place(PlaceCategory.HOTEL);
    var viewer = member();
    for (int i = 0; i < 14; i++) {
      var author = member();
      publish(author, place);
      if (i % 4 == 0) {
        USERS.block(viewer.id(), author.id());
      }
    }

    var first = body(call("GET", "/api/reviews?placeId=" + place, viewer.token()));
    var guest = body(call("GET", "/api/places/" + place + "/reviews", null));

    assertThat(first.path("items").size()).isEqualTo(10);
    assertThat(first.path("nextCursor").isNull()).isTrue();
    assertThat(guest.path("nextCursor").isNull()).isFalse();
  }
}
