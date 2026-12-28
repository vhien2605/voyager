package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static vt.voyager.place_service.domain.value.CriteriaSet.HOTEL;

import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vt.voyager.place_service.adapter.inbound.facade.AccountLockFacade;
import vt.voyager.place_service.adapter.inbound.facade.ReviewPhotoFacade;
import vt.voyager.place_service.domain.value.PlaceCategory;

/** TC-004, NFR-002: các cặp ghi đồng thời của viết, sửa, xoá. */
class ReviewRaceIntegrationTest extends ReviewTestSupport {
  private static final int ROUNDS = 10;

  @Autowired DataSource dataSource;
  @Autowired ReviewPhotoFacade photos;
  @Autowired AccountLockFacade locks;

  @Test
  void motTramNguoiCungVietMotNoi() {
    var place = place(PlaceCategory.HOTEL);
    var calls = new ArrayList<Callable<String>>();
    for (int i = 0; i < 100; i++) {
      var author = member();
      var body = draft(place, HOTEL, 1 + i % 5);
      calls.add(() -> outcome(post(author, body)));
    }

    assertThat(together(calls)).hasSize(100).containsOnly("201");

    assertThat(count("select review_count from place_ratings where place_id = ?", place))
        .isEqualTo(100);
    assertRatingMatchesReviews(place);
  }

  @Test
  void haiTabCungGuiLanDau() {
    for (int round = 0; round < ROUNDS; round++) {
      var place = place(PlaceCategory.HOTEL);
      var author = member();
      var one = draft(place, HOTEL, 5);
      var two = draft(place, HOTEL, 1);

      assertThat(together(both(() -> outcome(post(author, one)), () -> outcome(post(author, two)))))
          .containsExactlyInAnyOrder("201", "409 REVIEW_EXISTS");

      var same = draft(place(PlaceCategory.HOTEL), HOTEL, 5);
      assertThat(
              together(both(() -> outcome(post(author, same)), () -> outcome(post(author, same)))))
          .containsExactlyInAnyOrder("201", "200");
      assertRatingMatchesReviews(place);
    }
    assertThat(count("select count(*) from reviews where author_id in (select contributor_id from"
            + " review_sends group by contributor_id having count(*) > 2)"))
        .isZero();
  }

  @Test
  void motNguoiVietMuoiHaiNoiCungLucChiDuocMuoi() {
    var author = member();
    var places = new ArrayList<UUID>();
    var calls = new ArrayList<Callable<String>>();
    for (int i = 0; i < 12; i++) {
      var place = place(PlaceCategory.HOTEL);
      places.add(place);
      var body = draft(place, HOTEL, 4);
      calls.add(() -> outcome(post(author, body)));
    }

    var outcomes = together(calls);

    assertThat(outcomes).filteredOn("201"::equals).hasSize(10);
    assertThat(outcomes).filteredOn("429 REVIEW_LIMIT"::equals).hasSize(2);
    assertThat(count("select count(*) from reviews where author_id = ?", author.id()))
        .isEqualTo(10);
    places.forEach(this::assertRatingMatchesReviews);
  }

  @Test
  void haiMayCungSua() {
    var place = place(PlaceCategory.HOTEL);
    var author = member();
    var id = body(post(author, draft(place, HOTEL, 3))).path("id").asString();
    for (int version = 0; version < ROUNDS; version++) {
      var one = edit(version, HOTEL, 5);
      var two = edit(version, HOTEL, 1);

      assertThat(
              together(
                  both(() -> outcome(put(author, id, one)), () -> outcome(put(author, id, two)))))
          .containsExactlyInAnyOrder("200", "409 VERSION_CONFLICT");

      assertRatingMatchesReviews(place);
    }
  }

  @Test
  void suaDungLucXoa() {
    for (int round = 0; round < ROUNDS; round++) {
      var place = place(PlaceCategory.HOTEL);
      var author = member();
      var id = body(post(author, draft(place, HOTEL, 3))).path("id").asString();
      var next = edit(0, HOTEL, 5);

      var outcomes =
          together(both(() -> outcome(put(author, id, next)), () -> outcome(delete(author, id))));

      assertThat(outcomes.get(0)).isIn("200", "404 REVIEW_UNAVAILABLE");
      assertThat(outcomes.get(1)).isEqualTo("204");
      assertThat(count("select count(*) from reviews where id = ?::uuid", id)).isZero();
      assertRatingMatchesReviews(place);
    }
  }

  /** Đếm yêu cầu xoá bằng trigger: relay có thể phát và xoá dòng outbox bất cứ lúc nào. */
  @Test
  void ketQuaAnhDungLucXoaDanhGia() {
    jdbc.execute("create table outbox_log (type text, payload text)");
    jdbc.execute(
        "create function log_outbox() returns trigger language plpgsql as 'begin"
            + " insert into outbox_log values (new.type, new.payload); return new; end'");
    jdbc.execute(
        "create trigger log_outbox after insert on outbox_events"
            + " for each row execute function log_outbox()");
    try {
      var assets = new ArrayList<UUID>();
      for (int round = 0; round < ROUNDS; round++) {
        var author = member();
        var id =
            body(post(author, draft(place(PlaceCategory.HOTEL), HOTEL, 3))).path("id").asString();
        var photo = UUID.randomUUID();
        var asset = UUID.randomUUID();
        assets.add(asset);
        jdbc.update(
            "insert into review_photos (id, owner_id, review_id, position, status, object_key,"
                + " created_at, processing_at)"
                + " values (?, ?, ?::uuid, 0, 'PROCESSING', 'review/thu', now(), now())",
            photo, author.id(), id);
        Callable<String> result =
            () -> {
              photos.ready(photo, asset, 8, 8);
              return "xong";
            };

        assertThat(together(both(result, () -> outcome(delete(author, id)))))
            .containsExactly("xong", "204");
        assertThat(count("select count(*) from review_photos where id = ?", photo)).isZero();
      }

      for (var asset : assets) {
        assertThat(
                count(
                    "select count(*) from outbox_log where type = 'media.delete.requested'"
                        + " and payload like ?",
                    "%" + asset + "%"))
            .as(asset.toString())
            .isOne();
      }
    } finally {
      jdbc.execute("drop trigger log_outbox on outbox_events");
      jdbc.execute("drop function log_outbox()");
      jdbc.execute("drop table outbox_log");
    }
  }

  @Test
  void choKhoaQua2GiayThi409ChuKhongPhai500() throws SQLException {
    var place = place(PlaceCategory.HOTEL);
    post(member(), draft(place, HOTEL, 4));
    var author = member();
    var body = draft(place, HOTEL, 5);

    try (Connection holder = dataSource.getConnection()) {
      holder.setAutoCommit(false);
      try (var lock =
          holder.prepareStatement("select 1 from place_ratings where place_id = ? for update")) {
        lock.setObject(1, place);
        lock.executeQuery();
        long start = System.nanoTime();
        HttpResponse<String> response = post(author, body);
        assertThat(outcome(response)).isEqualTo("409 CONFLICT");
        assertThat(java.time.Duration.ofNanos(System.nanoTime() - start))
            .isBetween(java.time.Duration.ofSeconds(2), java.time.Duration.ofSeconds(5));
      } finally {
        holder.rollback();
        holder.setAutoCommit(true);
      }
    }
    // Giao dịch hỏng không để lại gì; gửi lại là xong.
    assertThat(post(author, body).statusCode()).isEqualTo(201);
    assertThat(count("select count(*) from review_sends where contributor_id = ?", author.id()))
        .isEqualTo(1);
    assertRatingMatchesReviews(place);
  }

  /** Khoá tài khoản đúng lúc người đó đang viết (EC-006). */
  @Test
  void khoaVoiViet() {
    for (int round = 0; round < ROUNDS; round++) {
      var place = place(PlaceCategory.HOTEL);
      var author = member();
      var body = draft(place, HOTEL, 5);
      USERS.lock(author.id());

      var outcomes =
          together(both(() -> outcome(post(author, body)), () -> lockNow(author)));

      assertThat(outcomes.get(0)).isIn("201", "403 FORBIDDEN");
      assertThat(count("select count(*) from reviews where place_id = ? and not hidden", place))
          .isZero();
      assertRatingMatchesReviews(place);
    }
  }

  @Test
  void khoaVoiSua() {
    for (int round = 0; round < ROUNDS; round++) {
      var place = place(PlaceCategory.HOTEL);
      var author = member();
      var id = body(post(author, draft(place, HOTEL, 3))).path("id").asString();
      var next = edit(0, HOTEL, 5);
      USERS.lock(author.id());

      var outcomes =
          together(both(() -> outcome(put(author, id, next)), () -> lockNow(author)));

      assertThat(outcomes.get(0)).isIn("200", "403 FORBIDDEN");
      assertThat(count("select count(*) from reviews where place_id = ? and hidden", place))
          .isEqualTo(1);
      assertRatingMatchesReviews(place);
    }
  }

  @Test
  void motTramNguoiCungBam() {
    var id = published(member());
    var calls = new ArrayList<Callable<String>>();
    for (int i = 0; i < 100; i++) {
      var voter = member();
      calls.add(() -> outcome(vote(voter, id, "YES")));
    }

    assertThat(together(calls)).hasSize(100).containsOnly("200");

    assertThat(count("select helpful_yes from reviews where id = ?::uuid", id)).isEqualTo(100);
    assertVotesMatch(id);
  }

  @Test
  void motNguoiBamCoVaKhongCungLuc() {
    for (int round = 0; round < ROUNDS; round++) {
      var id = published(member());
      var voter = member();

      assertThat(
              together(
                  both(
                      () -> outcome(vote(voter, id, "YES")),
                      () -> outcome(vote(voter, id, "NO")))))
          .containsOnly("200");

      assertThat(count("select count(*) from review_helpful where review_id = ?::uuid", id))
          .isEqualTo(1);
      assertVotesMatch(id);
    }
  }

  @Test
  void haiNguoiCungGo() {
    for (int round = 0; round < ROUNDS; round++) {
      var place = place(PlaceCategory.HOTEL);
      var id = body(post(member(), draft(place, HOTEL, 3))).path("id").asString();
      var one = staff("MODERATOR");
      var two = staff("ADMIN");

      assertThat(
              together(
                  both(() -> outcome(remove(one, id, 0)), () -> outcome(remove(two, id, 0)))))
          .containsExactlyInAnyOrder("204", "404 REVIEW_UNAVAILABLE");

      assertThat(count("select count(*) from review_removals where review_id = ?::uuid", id))
          .isEqualTo(1);
      assertRatingMatchesReviews(place);
    }
  }

  @Test
  void suaDungLucGo() {
    for (int round = 0; round < ROUNDS; round++) {
      var place = place(PlaceCategory.HOTEL);
      var author = member();
      var id = body(post(author, draft(place, HOTEL, 3))).path("id").asString();
      var next = edit(0, HOTEL, 5);
      var moderator = staff("MODERATOR");

      var outcomes =
          together(
              both(
                  () -> outcome(put(author, id, next)),
                  () -> outcome(remove(moderator, id, 0))));

      assertThat(outcomes)
          .isIn(
              List.of("200", "409 VERSION_CONFLICT"), List.of("404 REVIEW_UNAVAILABLE", "204"));
      assertRatingMatchesReviews(place);
    }
  }

  @Test
  void khoaVoiBam() {
    for (int round = 0; round < ROUNDS; round++) {
      var id = published(member());
      var voter = member();
      USERS.lock(voter.id());

      var outcomes =
          together(both(() -> outcome(vote(voter, id, "YES")), () -> lockNow(voter)));

      assertThat(outcomes.get(0)).isIn("200", "403 FORBIDDEN");
      assertThat(count("select helpful_yes from reviews where id = ?::uuid", id)).isZero();
      assertVotesMatch(id);
    }
  }

  private String published(Member author) {
    return body(post(author, draft(place(PlaceCategory.HOTEL), HOTEL, 4))).path("id").asString();
  }

  private String lockNow(Member author) {
    locks.recheck(author.id());
    return "";
  }

  private static <T> List<Callable<T>> both(Callable<T> one, Callable<T> two) {
    return List.of(one, two);
  }
}
