package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import tools.jackson.databind.JsonNode;

/** Gọi API nhóm; người và quan hệ bạn bè nằm ở user-service giả. */
abstract class GroupTestSupport extends AttachmentTestSupport {

  /** Một người mới, có tên, là bạn của {@code owner}. */
  Member friendOf(Member owner, String name) {
    var friend = member();
    USERS.befriend(owner.id(), friend.id());
    USERS.name(friend.id(), name);
    return friend;
  }

  List<Member> friendsOf(Member owner, int count) {
    return IntStream.range(0, count).mapToObj(i -> friendOf(owner, "Bạn " + i)).toList();
  }

  static List<UUID> ids(List<Member> members) {
    return members.stream().map(Member::id).toList();
  }

  static List<UUID> ids(Member... members) {
    return ids(List.of(members));
  }

  HttpResponse<String> createGroup(Member me, UUID clientId, String name, List<UUID> memberIds) {
    var body = new LinkedHashMap<String, Object>();
    body.put("clientRequestId", clientId);
    body.put("name", name);
    body.put("memberIds", memberIds);
    return send("POST", BASE + "/groups", me.token(), json.writeValueAsString(body));
  }

  /** Nhóm mới do {@code owner} lập; trả id. */
  String newGroup(Member owner, Member... others) {
    return newGroup(owner, List.of(others));
  }

  String newGroup(Member owner, List<Member> others) {
    var response = createGroup(owner, UUID.randomUUID(), "Đà Nẵng", ids(others));
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    return body(response).path("id").asString();
  }

  HttpResponse<String> rename(Member me, String group, String name, long version) {
    var body = new LinkedHashMap<String, Object>();
    body.put("name", name);
    body.put("version", version);
    return send("PATCH", BASE + "/" + group, me.token(), json.writeValueAsString(body));
  }

  HttpResponse<String> add(Member me, String group, List<UUID> userIds) {
    var body = new LinkedHashMap<String, Object>();
    body.put("userIds", userIds);
    return send("POST", BASE + "/" + group + "/members", me.token(), json.writeValueAsString(body));
  }

  HttpResponse<String> add(Member me, String group, Member... people) {
    return add(me, group, ids(people));
  }

  HttpResponse<String> remove(Member me, String group, Member who) {
    return call("DELETE", BASE + "/" + group + "/members/" + who.id(), me.token());
  }

  HttpResponse<String> leave(Member me, String group) {
    return remove(me, group, me);
  }

  static List<String> strings(JsonNode array) {
    var values = new ArrayList<String>();
    array.forEach(it -> values.add(it.asString()));
    return values;
  }

  static List<String> names(Member... members) {
    return ids(members).stream().map(UUID::toString).toList();
  }

  /** Thành viên trong database, theo thứ tự vào nhóm. */
  List<UUID> membersOf(String group) {
    return jdbc.queryForList(
        "select user_id from conversation_members where conversation_id = ?::uuid"
            + " order by joined_seq, joined_position",
        UUID.class,
        group);
  }

  List<UUID> adminsOf(String group) {
    return jdbc.queryForList(
        "select user_id from conversation_members"
            + " where conversation_id = ?::uuid and role = 'ADMIN'",
        UUID.class,
        group);
  }

  long lines(String group) {
    return jdbc.queryForObject(
        "select count(*) from messages where conversation_id = ?::uuid and kind = 'SYSTEM'",
        Long.class,
        group);
  }

  long deadlocks() {
    return jdbc.queryForObject(
        "select deadlocks from pg_stat_database where datname = current_database()", Long.class);
  }
}
