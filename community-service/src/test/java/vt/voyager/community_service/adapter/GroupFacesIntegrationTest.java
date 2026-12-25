package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** {@code faces}: hai người vào nhóm sớm nhất, không kể mình, để vẽ ảnh nhóm trong danh sách. */
class GroupFacesIntegrationTest extends GroupTestSupport {

  private JsonNode item(JsonNode page, String id) {
    return page.path("items")
        .valueStream()
        .filter(it -> it.path("id").asString().equals(id))
        .findFirst()
        .orElseThrow();
  }

  private static List<String> userIds(JsonNode people) {
    return people.valueStream().map(it -> it.path("userId").asString()).toList();
  }

  /** Thứ tự vào ngược với thứ tự id, để xếp theo id không qua được. */
  private List<Member> friendsInReverseIdOrder(Member owner, int count) {
    var friends = new ArrayList<>(friendsOf(owner, count));
    friends.sort(Comparator.comparing((Member it) -> it.id().toString()).reversed());
    return friends;
  }

  @Test
  void facesAreTheFirstTwoWhoJoinedWithoutMeAndAreAmongThePeople() {
    var a = member();
    var others = friendsInReverseIdOrder(a, 4);
    var id = newGroup(a, others);
    // Người vào đầu tiên viết tin cuối, nên những người khác trong faces chưa viết gì.
    assertThat(post(a, id, "chào").statusCode()).isEqualTo(201);

    var mine = body(list(a, ""));
    assertThat(strings(item(mine, id).path("faces")))
        .containsExactly(names(others.get(0), others.get(1)).toArray(String[]::new));
    assertThat(userIds(mine.path("people")))
        .containsExactlyInAnyOrder(
            names(a, others.get(0), others.get(1)).toArray(String[]::new));

    // Người vào thứ ba.
    var third = body(list(others.get(1), ""));
    assertThat(strings(item(third, id).path("faces")))
        .containsExactly(names(a, others.get(0)).toArray(String[]::new));
    assertThat(userIds(third.path("people")))
        .containsExactlyInAnyOrder(names(a, others.get(0)).toArray(String[]::new));
    assertThat(third.path("people").valueStream().map(it -> it.path("displayName").asString("")))
        .contains(USERS.names.get(others.get(0).id().toString()));
  }

  @Test
  void aSmallGroupHasFewerFacesAndADirectConversationNone() {
    var a = member();
    var others = friendsOf(a, 2);
    var two = newGroup(a, others);
    assertThat(leave(others.get(1), two).statusCode()).isEqualTo(204);
    var alone = newGroup(a, others);
    assertThat(remove(a, alone, others.get(0)).statusCode()).isEqualTo(204);
    assertThat(remove(a, alone, others.get(1)).statusCode()).isEqualTo(204);
    var chat = chat();
    post(chat.a(), chat.id(), "riêng");

    var page = body(list(a, ""));

    assertThat(strings(item(page, two).path("faces")))
        .containsExactly(others.get(0).id().toString());
    assertThat(item(page, alone).path("faces").isArray()).isTrue();
    assertThat(item(page, alone).path("faces")).isEmpty();
    var direct = item(body(list(chat.a(), "")), chat.id());
    assertThat(direct.path("faces").isArray()).isTrue();
    assertThat(direct.path("faces")).isEmpty();
  }

  @Test
  void twentyGroupsAskUserServiceForAtMostAHundredPeopleAtATime() {
    var me = member();
    var everyone = new ArrayList<UUID>();
    var faces = new ArrayList<UUID>();
    for (int i = 0; i < 20; i++) {
      var members = List.of(me, member(), member(), member());
      var id = group(members);
      // group() cho mọi người cùng thứ tự vào; đặt lại theo thứ tự trong danh sách.
      for (int position = 0; position < members.size(); position++) {
        jdbc.update(
            "update conversation_members set joined_position = ?"
                + " where conversation_id = ?::uuid and user_id = ?",
            position,
            id,
            members.get(position).id());
      }
      var subjects = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
      jdbc.update(
          "insert into messages (conversation_id, seq, sender_id, client_message_id, kind, body,"
              + " sent_at, action, subjects) values (?::uuid, 1, ?, gen_random_uuid(), 'SYSTEM',"
              + " '', now(), 'ADDED', string_to_array(?, ',')::uuid[])",
          id,
          members.get(3).id(),
          String.join(",", subjects.stream().map(UUID::toString).toList()));
      jdbc.update(
          "update conversations set last_seq = 1, last_message_at = now() where id = ?::uuid", id);
      faces.addAll(ids(members.get(1), members.get(2)));
      everyone.addAll(ids(members.get(1), members.get(2), members.get(3)));
      everyone.addAll(subjects);
    }
    faces.forEach(it -> USERS.name(it, "Mặt " + it));
    USERS.largestSummary.set(0);

    var page = body(list(me, ""));

    assertThat(page.path("items")).hasSize(20);
    assertThat(userIds(page.path("people")))
        .containsExactlyInAnyOrderElementsOf(everyone.stream().map(UUID::toString).toList());
    assertThat(USERS.largestSummary.get()).isBetween(1, 100);
    assertThat(
            page.path("people")
                .valueStream()
                .filter(it -> it.path("displayName").asString("").startsWith("Mặt ")))
        .hasSize(40);
  }
}
