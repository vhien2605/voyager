package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import vt.voyager.place_service.domain.value.PlaceCategory;

/**
 * TC-018, NFR-006: thêm bảo mật cho đánh giá không đổi hành vi của phần sẵn có; và hai chuỗi bảo
 * mật của ADR-003.
 */
@TestPropertySource(
    properties = "voyager.ingest.admin-token=" + PlaceContractIntegrationTest.ADMIN_TOKEN)
class PlaceContractIntegrationTest extends ReviewTestSupport {
  static final String ADMIN_TOKEN = "token-noi-bo-chi-dung-trong-test-0123456789";

  @Test
  void duongCongKhaiKhongDocTokenKhongThemHeader() {
    var place = place(PlaceCategory.HOTEL);
    var expired = token(UUID.randomUUID(), KEY, List.of("USER"), -3600);
    for (String request :
        List.of(
            "GET /api/places",
            "GET /api/places/filters",
            "GET /api/places/" + place,
            "GET /api/places/" + place + "/rating",
            "GET /api/places/khong-phai-ma",
            "GET /api/places/" + UUID.randomUUID(),
            "POST /api/places",
            "DELETE /api/places/" + place,
            "GET /khong-co")) {
      var parts = request.split(" ");
      var anonymous = call(parts[0], parts[1], null);
      for (String token : List.of("rac", expired, member().token())) {
        var response = call(parts[0], parts[1], token);
        assertThat(response.statusCode()).as(request).isEqualTo(anonymous.statusCode());
        // Lỗi mặc định của Spring mang giờ gọi.
        assertThat(response.body().replaceAll("\"timestamp\":\"[^\"]*\"", ""))
            .as(request)
            .isEqualTo(anonymous.body().replaceAll("\"timestamp\":\"[^\"]*\"", ""));
      }
      assertThat(anonymous.statusCode()).as(request).isNotIn(401, 403, 500);
      assertThat(anonymous.headers().map().keySet())
          .as(request)
          .doesNotContain(
              "cache-control", "x-content-type-options", "x-frame-options", "set-cookie",
              "www-authenticate");
    }
    assertThat(call("POST", "/api/places", null).statusCode()).isEqualTo(405);
  }

  @Test
  void internalChiMoBangTokenNoiBo() {
    var runs = "/internal/ingest-runs/" + UUID.randomUUID();
    var moderator = token(UUID.randomUUID(), KEY, List.of("USER", "SUPER_ADMIN"), 3600);

    assertThat(outcome(call("GET", runs, null))).isEqualTo("401 INVALID_INTERNAL_TOKEN");
    assertThat(outcome(call("GET", runs, moderator))).isEqualTo("401 INVALID_INTERNAL_TOKEN");
    assertThat(internal(runs).statusCode()).isEqualTo(404);
  }

  @Test
  void apiDanhGiaCanJwtCoVaiTroUser() {
    var path = "/api/reviews/mine?placeId=" + place(PlaceCategory.HOTEL);
    var id = UUID.randomUUID();
    for (String token :
        new String[] {
          null,
          "rac",
          token(id, KEY, List.of("USER"), -3600),
          token(id, ReviewTestSupport.key(), List.of("USER"), 3600)
        }) {
      assertThat(outcome(call("GET", path, token))).isEqualTo("401 UNAUTHENTICATED");
    }
    assertThat(outcome(call("GET", path, token(id, KEY, List.of(), 3600))))
        .isEqualTo("403 FORBIDDEN");
    assertThat(call("GET", path, token(id, KEY, List.of("USER"), 3600)).statusCode())
        .isEqualTo(200);
  }

  @Test
  void kiemDuyetCanModeratorTroLen() {
    var path = "/api/moderation/reviews/" + UUID.randomUUID() + "?version=0";
    assertThat(outcome(call("DELETE", path, null))).isEqualTo("401 UNAUTHENTICATED");
    assertThat(outcome(call("DELETE", path, member().token()))).isEqualTo("403 FORBIDDEN");
    for (String role : List.of("MODERATOR", "ADMIN", "SUPER_ADMIN")) {
      // Qua được bảo mật; controller gỡ thuộc task sau.
      assertThat(
              call("DELETE", path, token(UUID.randomUUID(), KEY, List.of("USER", role), 3600))
                  .statusCode())
          .as(role)
          .isEqualTo(404);
    }
  }

  @Test
  void phienDaThuHoiBiChan() {
    var me = member();
    var path = "/api/reviews/mine?placeId=" + place(PlaceCategory.HOTEL);
    redis.opsForValue().set("revoked:user:" + me.id(), Instant.now().toString());

    assertThat(outcome(call("GET", path, me.token()))).isEqualTo("401 UNAUTHENTICATED");
  }

  @Test
  void redisNgungThiKiemDuyetTra503ConApiThuongVanChay() {
    var path = "/api/reviews/mine?placeId=" + place(PlaceCategory.HOTEL);
    var moderator = token(UUID.randomUUID(), KEY, List.of("USER", "MODERATOR"), 3600);
    var docker = REDIS.getDockerClient();
    docker.pauseContainerCmd(REDIS.getContainerId()).exec();
    try {
      assertThat(call("GET", path, member().token()).statusCode()).isEqualTo(200);
      assertThat(
              outcome(
                  call(
                      "DELETE",
                      "/api/moderation/reviews/" + UUID.randomUUID() + "?version=0",
                      moderator)))
          .isEqualTo("503 DEPENDENCY_UNAVAILABLE");
    } finally {
      docker.unpauseContainerCmd(REDIS.getContainerId()).exec();
    }
  }

  private HttpResponse<String> internal(String path) {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("X-Internal-Token", ADMIN_TOKEN)
            .build();
    try {
      return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    } catch (java.io.IOException | InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }
}
