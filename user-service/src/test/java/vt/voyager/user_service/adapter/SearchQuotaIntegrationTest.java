package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** TC-018: 120 lượt tìm người trong 60 giây. */
class SearchQuotaIntegrationTest extends SocialTestSupport {

  @Test
  void theHundredAndTwentyFirstSearchIsRefusedUntilTheFirstOneIsAMinuteOld() {
    var an = member();
    var binh = member();
    Instant before = Instant.now();
    for (int i = 0; i < 120; i++) {
      assertThat(search(an).statusCode()).isEqualTo(200);
    }
    Instant after = Instant.now();

    var refused = search(an);

    assertThat(refused.statusCode()).isEqualTo(429);
    var problem = json.readTree(refused.body());
    assertThat(problem.get("code").asString()).isEqualTo("SEARCH_LIMIT");
    assertThat(Instant.parse(problem.get("retryAt").asString()))
        .isBetween(before.plusSeconds(59), after.plusSeconds(60));
    assertThat(search(binh).statusCode()).as("mỗi người một hạn").isEqualTo(200);
  }

  @Test
  void parallelSearchesDoNotSlipPastTheLimit() throws Exception {
    var an = member();
    var searches =
        IntStream.range(0, 140)
            .<Callable<HttpResponse<String>>>mapToObj(i -> () -> search(an))
            .toList();

    var statuses = together(searches).stream().map(HttpResponse::statusCode).toList();

    assertThat(statuses).filteredOn(it -> it == 200).hasSize(120);
    assertThat(statuses).filteredOn(it -> it == 429).hasSize(20);
  }

  private HttpResponse<String> search(Member member) {
    return send("POST", "/api/users/search", member.token(), "{\"q\":\"khong ai\"}");
  }
}
