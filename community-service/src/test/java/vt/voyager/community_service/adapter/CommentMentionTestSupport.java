package vt.voyager.community_service.adapter;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import vt.voyager.community_service.domain.value.PostVisibility;

/** Bình luận có nhắc tên. */
abstract class CommentMentionTestSupport extends CommentTestSupport {

  Member friend(Member of, String name) {
    var friend = named(name);
    USERS.befriend(of.id(), friend.id());
    return friend;
  }

  static Map<String, Object> mention(int number, Member person) {
    return Map.of("number", number, "userId", person.id());
  }

  HttpResponse<String> mentioning(
      Member me, UUID post, UUID replyTo, String text, List<?> mentions) {
    var body = new LinkedHashMap<String, Object>();
    body.put("clientCommentId", UUID.randomUUID());
    body.put("replyToId", replyTo);
    body.put("text", text);
    body.put("mentions", mentions);
    return send(
        "POST", POSTS + "/" + post + "/comments", me.token(), json.writeValueAsString(body));
  }

  HttpResponse<String> rewrite(
      Member me, UUID comment, long version, String text, List<?> mentions) {
    return send(
        "PUT",
        COMMENTS + "/" + comment,
        me.token(),
        json.writeValueAsString(Map.of("version", version, "text", text, "mentions", mentions)));
  }

  UUID created(HttpResponse<String> response) {
    if (response.statusCode() != 201) {
      throw new AssertionError(response.statusCode() + " " + response.body());
    }
    return UUID.fromString(body(response).path("id").asString());
  }

  UUID friendsPost(Member author) {
    return stored(author, PostVisibility.FRIENDS);
  }

  /** "số:người" của một bài hay bình luận, theo số. */
  List<String> mentionRows(UUID source) {
    return new ArrayList<>(
        jdbc.queryForList(
            "select number || ':' || user_id from mentions where source_id = ? order by number",
            String.class,
            source));
  }

  static String row(int number, Member person) {
    return number + ":" + person.id();
  }

  void forget(Member... members) {
    for (var member : members) {
      redis.delete("community:circle:" + member.id());
      redis.delete("community:user-summary:" + member.id());
    }
  }
}
