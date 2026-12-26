package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

/** TC-017: lịch sử tìm. */
class SearchHistoryIntegrationTest extends SocialTestSupport {
  private static final String PATH = "/api/users/me/searches";

  @Test
  void keepsTheTenNewestAndMovesARepeatedWordToTheTop() {
    var an = member();
    assertThat(add(an, "  Đà Lạt ").statusCode()).isEqualTo(204);
    String id = items(an).get(0).get("id").asString();
    add(an, "biển");

    add(an, "DA LAT");

    assertThat(texts(an)).containsExactly("DA LAT", "biển");
    assertThat(items(an).get(0).get("id").asString()).isEqualTo(id);
    assertThat(items(an).get(0).propertyNames())
        .containsExactlyInAnyOrder("id", "text", "searchedAt");

    for (int i = 1; i <= 9; i++) {
      add(an, "tu " + i);
    }
    assertThat(texts(an)).hasSize(10).startsWith("tu 9").endsWith("DA LAT");
    assertThat(rows(an)).isEqualTo(10);
  }

  @Test
  void deletingRemovesTheRowsAndOnlyOnesOwn() {
    var an = member();
    var binh = member();
    add(an, "biển");
    add(an, "núi");
    String id = items(an).get(0).get("id").asString();

    assertThat(items(binh)).isEmpty();
    assertThat(call("DELETE", PATH + "/" + id, binh.token()).statusCode()).isEqualTo(204);
    assertThat(call("DELETE", PATH, binh.token()).statusCode()).isEqualTo(204);
    assertThat(texts(an)).containsExactly("núi", "biển");

    assertThat(call("DELETE", PATH + "/" + id, an.token()).statusCode()).isEqualTo(204);
    assertThat(texts(an)).containsExactly("biển");
    assertThat(call("DELETE", PATH, an.token()).statusCode()).isEqualTo(204);
    assertThat(rows(an)).isZero();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"{}", "{\"text\":\"   \"}", "{\"text\":\"a\\u0000\"}", "{\"text\":\"a\\ud800\"}"})
  void refusesABadText(String body) {
    var an = member();

    var answer = send("POST", PATH, an.token(), body);

    assertThat(answer.statusCode()).as(answer.body()).isEqualTo(400);
    assertThat(answer.body()).contains("VALIDATION_FAILED", "\"field\":\"text\"");
    assertThat(rows(an)).isZero();
  }

  @Test
  void takesOneHundredCharactersAndNoMore() {
    var an = member();

    assertThat(add(an, "a".repeat(101)).statusCode()).isEqualTo(400);
    // Một ký tự ngoài BMP tính là một.
    assertThat(add(an, "\uD83C\uDF0A".repeat(100)).statusCode()).isEqualTo(204);
    assertThat(add(an, "a").statusCode()).isEqualTo(204);
    assertThat(rows(an)).isEqualTo(2);
  }

  @Test
  void theWordLeavesNoTraceOutsideTheHistory() {
    var an = member();
    jdbc.update("delete from outbox_events");

    add(an, "tu khoa bi mat");

    assertThat(
            jdbc.queryForObject(
                "select count(*) from activity_entries where user_id = ?", Integer.class, an.id()))
        .isZero();
    assertThat(jdbc.queryForObject("select count(*) from outbox_events", Integer.class)).isZero();
  }

  @Test
  void aStrangerWithoutAProfileHasNoHistory() {
    var id = UUID.randomUUID();
    var stranger = new Member(id, token(id, KEY, List.of("USER"), 300));

    assertThat(add(stranger, "biển").statusCode()).isEqualTo(404);
    assertThat(items(stranger)).isEmpty();
    assertThat(call("GET", PATH, null).statusCode()).isEqualTo(401);
  }

  @Test
  void twentySearchesAtOnceNeverLeaveMoreThanTenOrADuplicate() throws Exception {
    var an = member();
    var searches =
        IntStream.range(0, 20)
            .<Callable<HttpResponse<String>>>mapToObj(
                // 14 từ khác nhau, có cặp chỉ khác dấu và chữ hoa.
                i -> () -> add(an, i < 14 ? "biển " + i : "BIEN " + (i - 14)))
            .toList();

    assertThat(together(searches)).allMatch(it -> it.statusCode() == 204);
    assertThat(rows(an)).isEqualTo(10);
    assertThat(
            jdbc.queryForObject(
                "select count(distinct fold_text(text)) from search_history where user_id = ?",
                Integer.class,
                an.id()))
        .isEqualTo(10);
  }

  @Test
  void aDeletedWordDoesNotComeBackFromAWriteAtTheSameTime() throws Exception {
    var an = member();
    for (int round = 0; round < 10; round++) {
      add(an, "cu " + round);
      String id = items(an).get(0).get("id").asString();
      var tasks = new ArrayList<Callable<HttpResponse<String>>>();
      tasks.add(() -> call("DELETE", PATH + "/" + id, an.token()));
      tasks.add(() -> add(an, "moi a"));
      tasks.add(() -> add(an, "moi b"));

      assertThat(together(tasks)).allMatch(it -> it.statusCode() == 204);
      assertThat(texts(an)).doesNotContain("cu " + round);
    }
  }

  private HttpResponse<String> add(Member member, String text) {
    return send("POST", PATH, member.token(), json.writeValueAsString(Map.of("text", text)));
  }

  private List<JsonNode> items(Member member) {
    var answer = call("GET", PATH, member.token());
    assertThat(answer.statusCode()).isEqualTo(200);
    return StreamSupport.stream(
            json.readTree(answer.body()).get("items").spliterator(), false)
        .toList();
  }

  private List<String> texts(Member member) {
    return items(member).stream().map(item -> item.get("text").asString()).toList();
  }

  private int rows(Member member) {
    return jdbc.queryForObject(
        "select count(*) from search_history where user_id = ?", Integer.class, member.id());
  }
}
