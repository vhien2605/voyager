package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static vt.voyager.place_service.domain.value.CriteriaSet.HOTEL;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import vt.voyager.place_service.domain.value.PlaceCategory;

/** TC-011, FR-011: hữu ích hay không. */
class HelpfulVoteIntegrationTest extends ReviewTestSupport {

  private String publish(Member author, UUID place) {
    var response = post(author, draft(place, HOTEL, 4));
    assertThat(response.statusCode()).isEqualTo(201);
    return body(response).path("id").asString();
  }

  private JsonNode rows(UUID place, Member viewer) {
    return body(call("GET", "/api/reviews?placeId=" + place, viewer.token())).path("items");
  }

  private void assertAnswer(java.net.http.HttpResponse<String> response, int yes, String mine) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    assertThat(body(response).propertyNames()).containsExactlyInAnyOrder("helpfulCount", "myVote");
    assertThat(body(response).path("helpfulCount").asInt()).isEqualTo(yes);
    assertThat(body(response).path("myVote").asString(null)).isEqualTo(mine);
  }

  @Test
  void coKhongBoLapLaiSoLuonDung() {
    var place = place(PlaceCategory.HOTEL);
    var id = publish(member(), place);
    var one = member();
    var two = member();

    assertAnswer(vote(one, id, "YES"), 1, "YES");
    assertAnswer(vote(one, id, "YES"), 1, "YES");
    assertAnswer(vote(two, id, "YES"), 2, "YES");
    assertThat(rows(place, one).get(0).path("myVote").asString()).isEqualTo("YES");
    assertAnswer(vote(one, id, "NO"), 1, "NO");
    assertVotesMatch(id);
    var row = rows(place, one).get(0);
    assertThat(row.path("myVote").asString()).isEqualTo("NO");
    assertThat(row.path("helpfulCount").asInt()).isEqualTo(1);
    assertThat(row.has("helpfulNo")).isFalse();
    assertAnswer(unvote(one, id), 1, null);
    assertAnswer(unvote(one, id), 1, null);
    assertThat(rows(place, one).get(0).path("myVote").isNull()).isTrue();
    assertThat(count("select count(*) from review_helpful where review_id = ?::uuid", id))
        .isEqualTo(1);
    assertVotesMatch(id);
    assertThat(count("select count(*) from outbox_events")).isZero();
  }

  @Test
  void huuIchNhatXepTheoCoTruKhong() {
    var place = place(PlaceCategory.HOTEL);
    var older = publish(member(), place);
    var newer = publish(member(), place);
    var voter = member();

    vote(voter, older, "YES");
    var path = "/api/places/" + place + "/reviews";
    assertThat(body(call("GET", path, null)).path("items").get(0).path("id").asString())
        .isEqualTo(older);
    vote(voter, older, "NO");
    assertThat(body(call("GET", path, null)).path("items").get(0).path("id").asString())
        .isEqualTo(newer);
  }

  @Test
  void khongThayDuocThiCungMot404CuaMinhThi403() {
    var place = place(PlaceCategory.HOTEL);
    var author = member();
    var id = publish(author, place);
    var hiddenAuthor = member();
    var hidden = publish(hiddenAuthor, place);
    jdbc.update("update reviews set hidden = true where id = ?::uuid", hidden);
    var blocker = member();
    var blocked = member();
    USERS.block(blocker.id(), author.id());
    USERS.block(author.id(), blocked.id());

    assertThat(outcome(vote(author, id, "YES"))).isEqualTo("403 OWN_REVIEW");
    var bodies = new ArrayList<String>();
    for (var response :
        List.of(
            vote(member(), UUID.randomUUID(), "YES"),
            vote(member(), hidden, "YES"),
            vote(blocker, id, "YES"),
            vote(blocked, id, "NO"),
            unvote(blocker, id))) {
      assertThat(outcome(response)).isEqualTo("404 REVIEW_UNAVAILABLE");
      bodies.add(response.body());
    }
    assertThat(bodies.stream().distinct()).hasSize(1);
    assertThat(outcome(vote(member(), id, "MAYBE"))).isEqualTo("400 VALIDATION_FAILED");
    assertThat(
            outcome(send("PUT", "/api/reviews/" + id + "/vote", null, "{\"choice\":\"YES\"}")))
        .isEqualTo("401 UNAUTHENTICATED");
    assertThat(count("select count(*) from review_helpful where review_id = ?::uuid", id)).isZero();
  }

  @Test
  void quaSauMuoiLuotMotPhutThi429() {
    var id = publish(member(), place(PlaceCategory.HOTEL));
    var voter = member();
    for (int i = 0; i < 60; i++) {
      assertThat(vote(voter, id, i % 2 == 0 ? "YES" : "NO").statusCode()).isEqualTo(200);
    }

    var refused = vote(voter, id, "YES");
    assertThat(outcome(refused)).isEqualTo("429 VOTE_LIMIT");
    assertThat(Instant.parse(body(refused).path("retryAt").asString()))
        .isBetween(CLOCK.instant(), CLOCK.instant().plusSeconds(60));
    assertThat(outcome(unvote(voter, id))).isEqualTo("429 VOTE_LIMIT");
    CLOCK.advance(Duration.ofSeconds(61));
    assertThat(vote(voter, id, "YES").statusCode()).isEqualTo(200);
    assertVotesMatch(id);
  }

  @Test
  void redisNgungThiBoGioiHan() {
    var id = publish(member(), place(PlaceCategory.HOTEL));
    var voter = member();
    for (int i = 0; i < 60; i++) {
      vote(voter, id, "YES");
    }
    var docker = REDIS.getDockerClient();
    docker.pauseContainerCmd(REDIS.getContainerId()).exec();
    try {
      assertThat(outcome(vote(voter, id, "NO"))).isEqualTo("200");
    } finally {
      docker.unpauseContainerCmd(REDIS.getContainerId()).exec();
    }
    assertVotesMatch(id);
  }

  @Test
  void taiKhoanBiKhoaKhongBamDuocXoaDanhGiaThiMatLuot() {
    var place = place(PlaceCategory.HOTEL);
    var author = member();
    var id = publish(author, place);
    var voter = member();
    vote(voter, id, "YES");
    jdbc.update("update contributors set locked = true where contributor_id = ?", voter.id());

    assertThat(outcome(vote(voter, id, "NO"))).isEqualTo("403 FORBIDDEN");
    assertThat(outcome(delete(author, id))).isEqualTo("204");
    assertThat(count("select count(*) from review_helpful where review_id = ?::uuid", id)).isZero();
  }
}
