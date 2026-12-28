package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static vt.voyager.place_service.domain.value.CriteriaSet.HOTEL;

import com.zaxxer.hikari.HikariDataSource;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import vt.voyager.place_service.domain.value.PlaceCategory;

/** TC-017, FR-019: user-service, Redis, RabbitMQ (không có broker ở lớp này) ngừng. */
class ReviewResilienceIntegrationTest extends ReviewTestSupport {
  @Autowired DataSource dataSource;

  private JsonNode list(UUID place, Member viewer) {
    var response = call("GET", "/api/reviews?placeId=" + place, viewer.token());
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return body(response).path("items");
  }

  @Test
  void userServiceNgungThiVanDocVietSuaXoaTenDeTrong() {
    var place = place(PlaceCategory.HOTEL);
    var author = member();
    USERS.name(author.id(), "Minh Anh");
    USERS.down = true;

    var posted = post(author, draft(place, HOTEL, 4));
    assertThat(posted.statusCode()).isEqualTo(201);
    assertThat(body(posted).path("author").isNull()).isTrue();
    var id = body(posted).path("id").asString();
    assertThat(put(author, id, edit(0, HOTEL, 5)).statusCode()).isEqualTo(200);
    var shown = list(place, member());
    assertThat(shown.size()).isEqualTo(1);
    assertThat(shown.get(0).path("author").isNull()).isTrue();

    // Chưa hỏi được thì không nhớ: chạy lại là có tên ngay.
    USERS.down = false;
    assertThat(list(place, member()).get(0).path("author").path("displayName").asString())
        .isEqualTo("Minh Anh");
    assertThat(delete(author, id).statusCode()).isEqualTo(204);
  }

  @Test
  void nguoiDaBietLaChanNhauVanBiAnKhiUserServiceNgung() {
    var place = place(PlaceCategory.HOTEL);
    var author = member();
    post(author, draft(place, HOTEL, 4));
    var viewer = member();
    USERS.block(viewer.id(), author.id());
    assertThat(list(place, viewer).isEmpty()).isTrue();

    CLOCK.advance(Duration.ofSeconds(56));
    USERS.down = true;

    assertThat(list(place, viewer).isEmpty()).isTrue();
    // Chưa nhớ gì thì đọc như khách.
    var other = member();
    USERS.block(other.id(), author.id());
    assertThat(list(place, other).size()).isEqualTo(1);
  }

  @Test
  void tenVaDanhSachChanNhoNamMuoiLamGiay() {
    var place = place(PlaceCategory.HOTEL);
    var author = member();
    USERS.name(author.id(), "Minh Anh");
    post(author, draft(place, HOTEL, 4));
    var viewer = member();
    list(place, viewer);
    int summaries = USERS.summaryCalls.get();
    int circles = USERS.circleCalls.get();

    USERS.block(viewer.id(), author.id());
    assertThat(list(place, viewer).size()).isEqualTo(1);
    assertThat(USERS.summaryCalls).hasValue(summaries);
    assertThat(USERS.circleCalls).hasValue(circles);

    CLOCK.advance(Duration.ofSeconds(56));
    assertThat(list(place, viewer).isEmpty()).isTrue();
    assertThat(USERS.circleCalls).hasValue(circles + 1);
  }

  @Test
  void userServiceTreoThiCoHanVaKhongGiuKetNoiDatabase() throws Exception {
    var place = place(PlaceCategory.HOTEL);
    post(member(), draft(place, HOTEL, 4));
    var viewer = member();
    var held = USERS.hold();

    var reading =
        CompletableFuture.supplyAsync(
            () -> call("GET", "/api/reviews?placeId=" + place, viewer.token()));
    assertThat(held.asked().await(5, TimeUnit.SECONDS)).isTrue();
    assertThat(((HikariDataSource) dataSource).getHikariPoolMXBean().getActiveConnections())
        .isZero();

    // Không ai thả: hết thời gian chờ thì vẫn trả được trang.
    long start = System.nanoTime();
    var response = reading.get(15, TimeUnit.SECONDS);
    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(6));
  }

  @Test
  void rabbitNgungThiVanGoDuocThongBaoNamTrongOutbox() {
    var place = place(PlaceCategory.HOTEL);
    var id = body(post(member(), draft(place, HOTEL, 4))).path("id").asString();

    assertThat(outcome(remove(staff("MODERATOR"), id, 0))).isEqualTo("204");
    // Database dùng chung với lớp khác nên chỉ đếm dòng của địa điểm này.
    assertThat(
            count(
                "select count(*) from outbox_events where type = 'review.removed'"
                    + " and payload like '%' || ? || '%'",
                place.toString()))
        .isEqualTo(1);
  }

  @Test
  void redisNgungThiHoiThang() {
    var place = place(PlaceCategory.HOTEL);
    var author = member();
    USERS.name(author.id(), "Minh Anh");
    post(author, draft(place, HOTEL, 4));
    var viewer = member();
    var docker = REDIS.getDockerClient();
    docker.pauseContainerCmd(REDIS.getContainerId()).exec();
    try {
      var guest = call("GET", "/api/places/" + place + "/reviews", null);
      assertThat(guest.statusCode()).isEqualTo(200);
      assertThat(body(guest).path("items").get(0).path("author").path("displayName").asString())
          .isEqualTo("Minh Anh");
      // Đường thành viên cần Redis để xét phiên nhưng chỉ kiểm duyệt mới bắt buộc.
      USERS.block(viewer.id(), author.id());
      var member = call("GET", "/api/reviews?placeId=" + place, viewer.token());
      assertThat(member.statusCode()).as(member.body()).isEqualTo(200);
      assertThat(body(member).path("items").isEmpty()).isTrue();
    } finally {
      docker.unpauseContainerCmd(REDIS.getContainerId()).exec();
    }
  }
}
