package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;

/** TC-017: công tắc cá nhân hoá, thẻ mời, lưu sở thích; hai API nội bộ của bảng tin. */
class FeedPreferenceIntegrationTest extends SocialTestSupport {
  private static final String ROOT = "/api/users/me/preferences";

  @Test
  void aNewAccountIsPersonalizedAndStillInvited() {
    var an = member();

    assertThat(preferences(an).get("personalized").asBoolean()).isTrue();
    assertThat(preferences(an).get("inviteDismissed").asBoolean()).isFalse();
  }

  @Test
  void theSwitchAndTheInviteWorkWithoutAPreferenceRowAndKeepTheRest() {
    var an = member();

    assertThat(personalize(an, false).statusCode()).isEqualTo(204);
    assertThat(dismiss(an).statusCode()).isEqualTo(204);
    assertThat(preferences(an).get("personalized").asBoolean()).isFalse();
    assertThat(preferences(an).get("inviteDismissed").asBoolean()).isTrue();

    // Lưu cả cụm sở thích không đặt lại hai lựa chọn kia.
    putAll(an, "{\"styles\":[\"FOOD\"],\"budgetMinor\":5,\"budgetCurrency\":\"VND\"}");
    assertThat(preferences(an).get("personalized").asBoolean()).isFalse();
    assertThat(preferences(an).get("inviteDismissed").asBoolean()).isTrue();

    assertThat(personalize(an, true).statusCode()).isEqualTo(204);
    assertThat(preferences(an).get("personalized").asBoolean()).isTrue();
    assertThat(preferences(an).get("inviteDismissed").asBoolean()).isTrue();
    assertThat(preferences(an).get("budgetMinor").asInt()).isEqualTo(5);
  }

  @Test
  void savingInterestsReplacesOnlyTheInterests() {
    var an = member();
    assertThat(interests(an, "[\"CAFE\"]").statusCode()).as("chưa có dòng nào").isEqualTo(200);
    putAll(
        an,
        "{\"styles\":[\"FOOD\"],\"interests\":[\"CAFE\"],"
            + "\"budgetMinor\":5,\"budgetCurrency\":\"VND\"}");

    var answer = interests(an, "[\"MOUNTAIN\",\"BEACH\",\"BEACH\"]");

    assertThat(answer.body())
        .isEqualTo(
            "{\"styles\":[\"FOOD\"],\"interests\":[\"BEACH\",\"MOUNTAIN\"],"
                + "\"budgetMinor\":5,\"budgetCurrency\":\"VND\"}");
    assertThat(
            jdbc.queryForList(
                "select type from activity_entries where user_id = ?", String.class, an.id()))
        .containsOnly("PREFERENCE_UPDATED")
        .hasSize(3);
  }

  /** N10: đã lưu từ thẻ mời thì không hiện lại, kể cả khi sau đó xoá hết sở thích. */
  @Test
  void savingInterestsClosesTheInviteForGood() {
    var an = member();
    interests(an, "[\"CAFE\"]");

    putAll(an, "{}");

    assertThat(preferences(an).get("interests")).isEmpty();
    assertThat(preferences(an).get("inviteDismissed").asBoolean()).isTrue();
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "personalization | {}                        | enabled",
        "invite          | {}                        | dismissed",
        "invite          | {\"dismissed\":false}     | dismissed",
        "interests       | {\"interests\":[\"GOLF\"]} | interests"
      })
  void refusesAnInvalidValue(String path, String json, String field) {
    var an = member();

    var answer = send("PUT", ROOT + "/" + path, an.token(), json);

    assertThat(answer.statusCode()).as(answer.body()).isEqualTo(400);
    assertThat(answer.body()).contains("VALIDATION_FAILED", "\"field\":\"" + field + "\"");
  }

  @Test
  void answersNotFoundWhenThereIsNoProfileYet() {
    var id = UUID.randomUUID();
    var stranger = new Member(id, token(id, KEY, List.of("USER"), 300));

    assertThat(personalize(stranger, false).statusCode()).isEqualTo(404);
    assertThat(dismiss(stranger).statusCode()).isEqualTo(404);
    assertThat(interests(stranger, "[]").statusCode()).isEqualTo(404);
  }

  @Test
  void devicesSavingAtTheSameTimeDoNotOverwriteEachOther() throws Exception {
    for (int round = 0; round < 10; round++) {
      var an = member();

      var statuses =
          together(
                  List.<Callable<HttpResponse<String>>>of(
                      () -> personalize(an, false),
                      () -> dismiss(an),
                      () -> interests(an, "[\"BEACH\"]"),
                      () ->
                          send(
                              "PUT",
                              ROOT,
                              an.token(),
                              "{\"styles\":[\"FOOD\"],\"interests\":[\"CAFE\"]}")))
              .stream()
              .map(HttpResponse::statusCode)
              .toList();

      assertThat(statuses).containsExactly(204, 204, 200, 200);
      var saved = preferences(an);
      assertThat(saved.get("personalized").asBoolean()).isFalse();
      assertThat(saved.get("inviteDismissed").asBoolean()).isTrue();
      assertThat(saved.get("styles").toString()).isEqualTo("[\"FOOD\"]");
      assertThat(saved.get("interests").toString()).isIn("[\"BEACH\"]", "[\"CAFE\"]");
    }
  }

  @Test
  void twentyInterestSavesAtOnceLeaveOneOfTheLists() throws Exception {
    var an = member();
    var saves =
        java.util.stream.IntStream.range(0, 20)
            .<Callable<HttpResponse<String>>>mapToObj(
                i -> () -> interests(an, i % 2 == 0 ? "[\"BEACH\",\"CAFE\"]" : "[\"FOOD\"]"))
            .toList();

    assertThat(together(saves)).allMatch(it -> it.statusCode() == 200);
    assertThat(preferences(an).get("interests").toString())
        .isIn("[\"BEACH\",\"CAFE\"]", "[\"FOOD\"]");
  }

  @Test
  void theFeedProfileNeedsItsOwnScope() {
    var an = member();
    String path = "/internal/users/" + an.id() + "/feed-profile";

    assertThat(call("GET", path, null).statusCode()).isEqualTo(401);
    assertThat(call("GET", path, an.token()).statusCode()).isEqualTo(403);
    assertThat(call("GET", path, serviceToken("social.internal.read")).statusCode())
        .isEqualTo(403);
    String scope = "profile.internal.read";
    assertThat(call("GET", path, serviceToken(scope)).body())
        .isEqualTo("{\"interests\":[],\"styles\":[],\"personalized\":true}");

    putAll(an, "{\"styles\":[\"NATURE\"],\"interests\":[\"BEACH\"]}");
    personalize(an, false);

    assertThat(call("GET", path, serviceToken(scope)).body())
        .isEqualTo("{\"interests\":[\"BEACH\"],\"styles\":[\"NATURE\"],\"personalized\":false}");
    assertThat(
            call(
                    "GET",
                    "/internal/users/" + UUID.randomUUID() + "/feed-profile",
                    serviceToken(scope))
                .body())
        .isEqualTo("{\"interests\":[],\"styles\":[],\"personalized\":true}");
    assertThat(call("GET", "/internal/users/locked", serviceToken(scope)).statusCode())
        .isEqualTo(403);
  }

  @Test
  void theLockedAccountsAreListed() {
    var an = member();
    var binh = member();
    jdbc.update("update users set locked = true where user_id = ?", binh.id());
    String path = "/internal/users/locked";

    assertThat(call("GET", path, an.token()).statusCode()).isEqualTo(403);
    var answer = call("GET", path, serviceToken("social.internal.read"));

    assertThat(answer.statusCode()).isEqualTo(200);
    assertThat(answer.body())
        .startsWith("{\"ids\":[")
        .contains(binh.id().toString())
        .doesNotContain(an.id().toString());
    jdbc.update("update users set locked = false where user_id = ?", binh.id());
  }

  private JsonNode preferences(Member member) {
    return json.readTree(call("GET", "/api/users/me", member.token()).body()).get("preferences");
  }

  private HttpResponse<String> personalize(Member member, boolean enabled) {
    return send(
        "PUT", ROOT + "/personalization", member.token(), "{\"enabled\":" + enabled + "}");
  }

  private HttpResponse<String> dismiss(Member member) {
    return send("PUT", ROOT + "/invite", member.token(), "{\"dismissed\":true}");
  }

  private HttpResponse<String> interests(Member member, String list) {
    return send("PUT", ROOT + "/interests", member.token(), "{\"interests\":" + list + "}");
  }

  private void putAll(Member member, String body) {
    assertThat(send("PUT", ROOT, member.token(), body).statusCode()).isEqualTo(200);
  }
}
