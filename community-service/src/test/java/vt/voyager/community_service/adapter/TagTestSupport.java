package vt.voyager.community_service.adapter;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** Hashtag và nhắc tên. */
abstract class TagTestSupport extends PostTestSupport {

  static Map<String, Object> mention(int number, Object user) {
    var entry = new LinkedHashMap<String, Object>();
    entry.put("number", number);
    entry.put("userId", user instanceof Member member ? member.id() : user);
    return entry;
  }

  static Map<String, Object> marked(String text, String visibility, List<?> mentions) {
    var body = draft(UUID.randomUUID(), text, visibility);
    body.put("mentions", mentions);
    return body;
  }

  static UUID id(HttpResponse<String> response) {
    return UUID.fromString(tools.jackson.databind.json.JsonMapper.shared().readTree(response.body()).path("id").asString());
  }

  HttpResponse<String> tagged(Member me, Map<String, Object> body) {
    return send("POST", "/api/hashtags/posts", me.token(), json.writeValueAsString(body));
  }

  HttpResponse<String> tagged(Member me, String tag) {
    return tagged(me, Map.of("tag", tag));
  }

  /** Mã các bài của một trang, theo thứ tự trả về. */
  List<UUID> ids(HttpResponse<String> page) {
    var ids = new ArrayList<UUID>();
    for (JsonNode item : body(page).path("items")) {
      ids.add(UUID.fromString(item.path("id").asString()));
    }
    return ids;
  }

  List<String> tagRows(UUID post) {
    return jdbc.queryForList(
        "select tag from post_hashtags where post_id = ? order by tag", String.class, post);
  }

  /** "số:người" của một bài, theo số. */
  List<String> mentionRows(UUID post) {
    return jdbc.queryForList(
        "select number || ':' || user_id from mentions where post_id = ? order by number",
        String.class,
        post);
  }

  static String row(int number, Member person) {
    return number + ":" + person.id();
  }
}
