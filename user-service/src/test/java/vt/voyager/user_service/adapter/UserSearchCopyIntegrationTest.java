package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** TC-026: event đổi thông tin tìm kiếm và API nội bộ cho recommend-service đọc lại. */
class UserSearchCopyIntegrationTest extends SocialTestSupport {
  private static final String SCOPE = "users.index.read";

  @BeforeEach
  void clean() {
    jdbc.execute("truncate users cascade");
    jdbc.execute("delete from outbox_events");
  }

  private List<String> changed() {
    return jdbc.queryForList(
        "select payload from outbox_events where type = 'user.search.changed'", String.class);
  }

  private void forget() {
    jdbc.update("delete from outbox_events");
  }

  private HttpResponse<String> rename(Member member, String name, int version) {
    return send(
        "PUT",
        "/api/users/me",
        member.token(),
        "{\"displayName\":\"" + name + "\",\"language\":\"vi\",\"currency\":\"VND\",\"version\":"
            + version + "}");
  }

  private HttpResponse<String> username(Member member, String value) {
    return send(
        "PUT", "/api/users/me/username", member.token(), "{\"username\":\"" + value + "\"}");
  }

  @Test
  void theFirstSignInSaysSoOnceAndCarriesOnlyTheId() {
    var an = member();
    call("GET", "/api/users/me", an.token());

    assertThat(changed()).containsExactly("{\"userId\":\"" + an.id() + "\"}");
  }

  @Test
  void aNewNameOrUsernameSaysSoButNothingElseDoes() {
    var an = member();
    forget();

    assertThat(rename(an, "Tên Mới", 0).statusCode()).isEqualTo(200);
    assertThat(changed()).hasSize(1);
    forget();
    assertThat(rename(an, "Tên Mới", 1).statusCode()).isEqualTo(200);
    assertThat(changed()).as("tên không đổi").isEmpty();

    assertThat(username(an, "ten.moi").statusCode()).isEqualTo(200);
    assertThat(changed()).containsExactly("{\"userId\":\"" + an.id() + "\"}");
    forget();
    assertThat(username(an, "Ten.Moi").statusCode()).isEqualTo(200);
    assertThat(changed()).as("chỉ đổi kiểu chữ").isEmpty();
  }

  /** Cùng giao dịch: không ghi được event thì thay đổi cũng không còn. */
  @Test
  void aChangeWithoutItsEventIsNotKept() {
    var an = member();
    jdbc.execute(
        "create function refuse_search_event() returns trigger language plpgsql as"
            + " $$ begin raise exception 'no'; end $$");
    jdbc.execute(
        "create trigger refuse before insert on outbox_events for each row"
            + " when (new.type = 'user.search.changed') execute function refuse_search_event()");
    try {
      assertThat(rename(an, "Không Được", 0).statusCode()).isGreaterThanOrEqualTo(400);
      assertThat(username(an, "khong.duoc").statusCode()).isGreaterThanOrEqualTo(400);
      var late = new Member(UUID.randomUUID(), token(UUID.randomUUID(), KEY, List.of("USER"), 300));
      assertThat(call("GET", "/api/users/me", late.token()).statusCode())
          .isGreaterThanOrEqualTo(400);
    } finally {
      jdbc.execute("drop trigger refuse on outbox_events");
      jdbc.execute("drop function refuse_search_event");
    }

    assertThat(
            jdbc.queryForList(
                "select u.display_name || ' ' || n.username_key from users u join usernames n"
                    + " on n.user_id = u.user_id",
                String.class))
        .singleElement()
        .asString()
        .startsWith("Nguyen An user_");
  }

  private JsonNode copies(Object ids) {
    return read(
        send("POST", "/internal/users/copies", serviceToken(SCOPE), "{\"ids\":" + ids + "}"));
  }

  private static String quoted(List<UUID> ids) {
    return ids.stream().map(it -> "\"" + it + "\"").collect(Collectors.joining(",", "[", "]"));
  }

  @Test
  void aCopyIsTheFoldedNameTheActiveUsernameAndTheLock() {
    var an = member();
    jdbc.update("update users set display_name = 'Đỗ Ánh', locked = true where user_id = ?", an.id());
    username(an, "Do.Anh");

    var items = copies(quoted(List.of(an.id(), UUID.randomUUID()))).get("items");

    assertThat(items).hasSize(1);
    assertThat(items.get(0).propertyNames())
        .containsExactlyInAnyOrder("id", "name", "username", "locked");
    assertThat(items.get(0).get("name").asString()).isEqualTo("do anh");
    assertThat(items.get(0).get("username").asString()).isEqualTo("do.anh");
    assertThat(items.get(0).get("locked").asBoolean()).isTrue();
    assertThat(copies("[]").get("items")).isEmpty();
  }

  @Test
  void allCopiesAreReadByIdPageByPage() {
    var all = IntStream.range(0, 5).mapToObj(i -> member().id().toString()).sorted().toList();
    var read = new ArrayList<String>();
    String after = null;
    do {
      var page =
          read(
              call(
                  "GET",
                  "/internal/users/copies?limit=2" + (after == null ? "" : "&after=" + after),
                  serviceToken(SCOPE)));
      StreamSupport.stream(page.get("items").spliterator(), false)
          .forEach(it -> read.add(it.get("id").asString()));
      after = page.get("next").isNull() ? null : page.get("next").asString();
    } while (after != null);

    assertThat(read).containsExactlyElementsOf(all);
  }

  @Test
  void onlyRecommendServiceReadsCopiesAndNotTooManyAtOnce() {
    var an = member();
    var ids = IntStream.range(0, 101).mapToObj(i -> UUID.randomUUID()).toList();

    assertThat(
            send("POST", "/internal/users/copies", serviceToken(SCOPE), "{\"ids\":" + quoted(ids) + "}")
                .statusCode())
        .isEqualTo(400);
    assertThat(
            send("POST", "/internal/users/copies", serviceToken(SCOPE), "{}").statusCode())
        .isEqualTo(400);
    for (var limit : List.of("0", "501")) {
      assertThat(
              call("GET", "/internal/users/copies?limit=" + limit, serviceToken(SCOPE))
                  .statusCode())
          .isEqualTo(400);
    }
    for (var token :
        Map.of("social", serviceToken("social.internal.read"), "member", an.token()).values()) {
      assertThat(call("GET", "/internal/users/copies", token).statusCode()).isEqualTo(403);
      assertThat(
              send("POST", "/internal/users/copies", token, "{\"ids\":[]}").statusCode())
          .isEqualTo(403);
    }
    assertThat(call("GET", "/internal/users/locked", serviceToken(SCOPE)).statusCode())
        .isEqualTo(403);
  }
}
