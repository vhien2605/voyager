package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** TC-018: 60 lần tìm bài và 120 lần gợi ý trong 60 giây trượt. */
class SearchQuotaIntegrationTest extends SearchTestSupport {

  private HttpResponse<String> posts(Member me) {
    return send("POST", "/api/search/posts", me.token(), "{\"q\":\"da lat\"}");
  }

  private HttpResponse<String> tags(Member me) {
    return send("POST", "/api/search/hashtags", me.token(), "{\"q\":\"da\",\"limit\":3}");
  }

  private void refused(HttpResponse<String> response, String code, Instant retryAt) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(429);
    assertThat(code(response)).isEqualTo(code);
    assertThat(Instant.parse(body(response).path("retryAt").asString()))
        .isBetween(retryAt, retryAt.plusSeconds(20));
  }

  private void limit(int max, String code, Member me, Callable<HttpResponse<String>> search)
      throws Exception {
    // Lời gọi đầu tới service khác (token, kết nối) chậm hơn hẳn: cả loạt cùng lúc khi còn nguội sẽ
    // hết chỗ chờ và nhận 503, che mất điều cần kiểm ở đây là giới hạn lượt.
    var other = named("Gọi trước");
    assertThat(List.of(posts(other).statusCode(), tags(other).statusCode()))
        .containsExactly(200, 200);
    var started = CLOCK.instant().minusMillis(1);
    var together =
        together(IntStream.range(0, max + 5).mapToObj(i -> search).toList()).stream()
            .map(HttpResponse::statusCode)
            .toList();

    // Gọi song song không lọt.
    assertThat(together).filteredOn(it -> it == 200).hasSize(max);
    assertThat(together).filteredOn(it -> it == 429).hasSize(5);
    refused(search.call(), code, started.plusSeconds(60));

    CLOCK.advance(Duration.ofSeconds(61));
    assertThat(search.call().statusCode()).isEqualTo(200);
  }

  @Test
  void theSixtyFirstPostSearchInAMinuteIsRefused() throws Exception {
    var me = named("Tôi");
    limit(60, "SEARCH_LIMIT", me, () -> posts(me));
  }

  @Test
  void the121stHashtagSearchInAMinuteIsRefusedAndOnlyThatKind() throws Exception {
    var me = named("Tôi");
    limit(120, "SUGGEST_LIMIT", me, () -> tags(me));
    assertThat(List.of(posts(me).statusCode(), tags(named("Khác")).statusCode()))
        .containsExactly(200, 200);
  }
}
