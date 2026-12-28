package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static vt.voyager.place_service.domain.value.CriteriaSet.HOTEL;

import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import vt.voyager.place_service.adapter.inbound.facade.AccountLockFacade;
import vt.voyager.place_service.domain.value.PlaceCategory;

/** TC-007, NFR-004, NFR-005: khoá tài khoản qua event, RabbitMQ thật. */
@TestPropertySource(
    properties = {
      "spring.rabbitmq.listener.simple.auto-startup=true",
      "voyager.events.retry.delay=300ms"
    })
class AccountLockIntegrationTest extends ReviewTestSupport {

  @ServiceConnection
  static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4.1-management-alpine");

  static {
    RABBIT.start();
  }

  @Autowired RabbitTemplate rabbit;
  @Autowired AmqpAdmin admin;
  @Autowired AccountLockFacade locks;
  @Autowired DataSource dataSource;

  /** Như user-service phát. */
  private void announce(UUID user) {
    rabbit.send(
        "voyager.user",
        "user.lock.changed",
        MessageBuilder.withBody(event(user).getBytes()).build());
  }

  private static String event(UUID user) {
    return "{\"eventId\":\"%s\",\"type\":\"user.lock.changed\",\"version\":1,\"source\":\"user-service\",\"payload\":{\"userId\":\"%s\"}}"
        .formatted(UUID.randomUUID(), user);
  }

  private static void await(BooleanSupplier done) {
    long deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
    while (!done.getAsBoolean()) {
      assertThat(System.nanoTime()).as("quá 60 giây").isLessThan(deadline);
      Thread.onSpinWait();
    }
  }

  /** Người viết {@code places} nơi, mỗi nơi đã có đánh giá 2 sao của người khác. */
  private List<UUID> written(Member author, int places) {
    var all = new ArrayList<UUID>();
    for (int i = 0; i < places; i++) {
      var place = place(PlaceCategory.HOTEL);
      assertThat(post(member(), draft(place, HOTEL, 2)).statusCode()).isEqualTo(201);
      // Đủ 10 lượt một ngày thì sang ngày khác.
      if (i > 0 && i % 10 == 0) {
        CLOCK.advance(Duration.ofDays(2));
      }
      assertThat(post(author, draft(place, HOTEL, 5)).statusCode()).isEqualTo(201);
      all.add(place);
    }
    return all;
  }

  private int hidden(UUID author) {
    return count("select count(*) from reviews where author_id = ? and hidden", author);
  }

  private boolean flagged(UUID user) {
    return count(
            "select count(*) from contributors where contributor_id = ? and locked", user)
        == 1;
  }

  private List<Map<String, Object>> ratings(List<UUID> places) {
    return places.stream()
        .map(
            place ->
                jdbc.queryForMap(
                    "select review_count, level_sum, shown_tenths, rank from place_ratings"
                        + " where place_id = ?",
                    place))
        .toList();
  }

  @Test
  void khoaAnDuVaTinhLaiMoKhoaThiNhuCuEventLapKhongSaoNhatLa() {
    var author = member();
    var places = written(author, 100);
    var voted = otherReviews(places);
    for (int i = 0; i < voted.size(); i++) {
      if (i % 60 == 0) {
        CLOCK.advance(Duration.ofSeconds(61));
      }
      assertThat(vote(author, voted.get(i), "YES").statusCode()).isEqualTo(200);
    }
    var before = ratings(places);

    USERS.lock(author.id());
    long start = System.nanoTime();
    announce(author.id());
    await(() -> hidden(author.id()) == 100);
    System.out.println("NFR-004 khoá 100 đánh giá: " + (System.nanoTime() - start) / 1_000_000 + " ms");
    assertThat(helpful(voted)).isZero();
    voted.forEach(this::assertVotesMatch);
    places.forEach(this::assertRatingMatchesReviews);
    assertThat(
            body(call("GET", "/api/places/" + places.getFirst() + "/reviews", null))
                .path("items")
                .size())
        .isEqualTo(1);
    var locked = ratings(places);

    announce(author.id());
    announce(author.id());
    await(() -> queueEmpty());
    assertThat(ratings(places)).isEqualTo(locked);

    USERS.unlock(author.id());
    announce(author.id());
    await(() -> hidden(author.id()) == 0 && !flagged(author.id()));
    assertThat(ratings(places)).isEqualTo(before);
    assertThat(helpful(voted)).isEqualTo(100);
    voted.forEach(this::assertVotesMatch);
    places.forEach(this::assertRatingMatchesReviews);
  }

  /** Đánh giá của người khác ở các nơi ấy. */
  private List<UUID> otherReviews(List<UUID> places) {
    return places.stream()
        .map(
            place ->
                jdbc.queryForObject(
                    "select id from reviews where place_id = ? and level = 40", UUID.class, place))
        .toList();
  }

  private int helpful(List<UUID> reviews) {
    return reviews.stream()
        .mapToInt(id -> count("select helpful_yes from reviews where id = ?", id))
        .sum();
  }

  private boolean queueEmpty() {
    var info = admin.getQueueInfo("place.accounts.q");
    return info != null && info.getMessageCount() == 0;
  }

  @Test
  void khoaNguoiVuaVietVuaBamThiDanhGiaLanLuotCuaHoDeuDung() {
    var author = member();
    var place = written(author, 1).getFirst();
    var other = otherReviews(List.of(place)).getFirst();
    var own =
        jdbc.queryForObject(
            "select id from reviews where author_id = ?", UUID.class, author.id());
    var fan = member();
    vote(author, other, "NO");
    vote(fan, own, "YES");

    USERS.lock(author.id());
    announce(author.id());
    await(() -> hidden(author.id()) == 1);

    // Lượt của người khác trên đánh giá bị ẩn giữ nguyên; lượt của người bị khoá thì không tính.
    assertThat(count("select helpful_yes from reviews where id = ?", own)).isEqualTo(1);
    assertThat(count("select helpful_no from reviews where id = ?", other)).isZero();
    USERS.unlock(author.id());
    announce(author.id());
    await(() -> hidden(author.id()) == 0);
    assertThat(count("select helpful_no from reviews where id = ?", other)).isEqualTo(1);
    assertVotesMatch(other);
    assertVotesMatch(own);
  }

  @Test
  void eventCuToiSauVanRaTrangThaiHienTai() {
    var author = member();
    var places = written(author, 1);
    var marker = UUID.randomUUID();

    // Khoá rồi mở ngay: cả hai event tới khi user-service đã ở trạng thái mở.
    USERS.lock(author.id());
    USERS.unlock(author.id());
    announce(author.id());
    announce(author.id());
    USERS.lock(marker);
    announce(marker);

    await(() -> flagged(marker));
    assertThat(hidden(author.id())).isZero();
    places.forEach(this::assertRatingMatchesReviews);
  }

  @Test
  void nguoiChuaVietBiKhoaVanDuocGhiCoNenKhongVietDuoc() {
    var newcomer = member();
    USERS.lock(newcomer.id());

    announce(newcomer.id());
    await(() -> flagged(newcomer.id()));

    var place = place(PlaceCategory.HOTEL);
    assertThat(outcome(post(newcomer, draft(place, HOTEL, 5)))).isEqualTo("403 FORBIDDEN");
  }

  @Test
  void userServiceNgungThiKhongDoiGiChayLaiThiTuXong() {
    var author = member();
    var places = written(author, 2);
    USERS.lock(author.id());
    USERS.down = true;
    int asked = USERS.lockedCalls.get();

    announce(author.id());
    await(() -> USERS.lockedCalls.get() >= asked + 3);
    assertThat(hidden(author.id())).isZero();

    USERS.down = false;
    await(() -> hidden(author.id()) == 2);
    places.forEach(this::assertRatingMatchesReviews);
  }

  @Test
  void quaHanThuLaiVaEventHongVaoDlqKhongChanHang() {
    admin.purgeQueue("place.accounts.q.dlq", false);
    USERS.down = true;
    var late = MessageBuilder.withBody(event(UUID.randomUUID()).getBytes()).build();
    late.getMessageProperties()
        .setHeader("x-first-failure", System.currentTimeMillis() - Duration.ofMinutes(16).toMillis());
    rabbit.send("", "place.accounts.q", late);
    assertThat(rabbit.receive("place.accounts.q.dlq", 10_000)).isNotNull();
    USERS.down = false;

    rabbit.send("", "place.accounts.q", MessageBuilder.withBody("{}".getBytes()).build());
    var user = UUID.randomUUID();
    USERS.lock(user);
    announce(user);

    assertThat(rabbit.receive("place.accounts.q.dlq", 10_000)).isNotNull();
    await(() -> flagged(user));
  }

  @Test
  void matEventThiLuotSoatVot() {
    var author = member();
    var places = written(author, 2);

    USERS.lock(author.id());
    USERS.down = true;
    locks.sweep();
    USERS.down = false;
    assertThat(hidden(author.id())).isZero();
    locks.sweep();
    await(() -> hidden(author.id()) == 2);
    places.forEach(this::assertRatingMatchesReviews);

    USERS.unlock(author.id());
    locks.sweep();
    await(() -> hidden(author.id()) == 0);
    places.forEach(this::assertRatingMatchesReviews);
  }

  @Test
  void choKhoaQuaHaiGiayThiThuLaiKhongMatEvent() throws SQLException {
    var author = member();
    written(author, 1);
    USERS.lock(author.id());
    try (var holder = dataSource.getConnection()) {
      holder.setAutoCommit(false);
      try (var lock =
          holder.prepareStatement(
              "select 1 from contributors where contributor_id = ? for update")) {
        lock.setObject(1, author.id());
        lock.executeQuery();
        int asked = USERS.lockedCalls.get();
        announce(author.id());
        // Lần hỏi thứ hai chỉ có sau khi lần đầu hết hạn chờ khoá.
        await(() -> USERS.lockedCalls.get() >= asked + 2);
        assertThat(hidden(author.id())).isZero();
      }
      holder.rollback();
    }
    await(() -> hidden(author.id()) == 1);
  }
}
