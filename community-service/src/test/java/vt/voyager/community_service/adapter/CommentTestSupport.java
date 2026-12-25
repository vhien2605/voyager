package vt.voyager.community_service.adapter;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import vt.voyager.community_service.domain.value.PostVisibility;

/** Gọi API bình luận và đếm dòng trong database. */
abstract class CommentTestSupport extends PostTestSupport {
  static final String COMMENTS = "/api/comments";

  HttpResponse<String> comment(Member me, UUID post, UUID clientId, UUID replyTo, String text) {
    var body = new LinkedHashMap<String, Object>();
    body.put("clientCommentId", clientId);
    body.put("replyToId", replyTo);
    body.put("text", text);
    return send(
        "POST", POSTS + "/" + post + "/comments", me.token(), json.writeValueAsString(body));
  }

  HttpResponse<String> comment(Member me, UUID post, String text) {
    return comment(me, post, UUID.randomUUID(), null, text);
  }

  /** Bình luận phải được nhận; trả mã của nó. */
  UUID said(Member me, UUID post, UUID replyTo, String text) {
    var response = comment(me, post, UUID.randomUUID(), replyTo, text);
    if (response.statusCode() != 201) {
      throw new AssertionError(response.statusCode() + " " + response.body());
    }
    return UUID.fromString(body(response).path("id").asString());
  }

  UUID openPost(Member author) {
    return stored(author, PostVisibility.PUBLIC);
  }

  HttpResponse<String> roots(Member me, UUID post, String query) {
    return call("GET", POSTS + "/" + post + "/comments" + query, me.token());
  }

  HttpResponse<String> replies(Member me, UUID root, String query) {
    return call("GET", COMMENTS + "/" + root + "/replies" + query, me.token());
  }

  HttpResponse<String> one(Member me, UUID comment) {
    return call("GET", COMMENTS + "/" + comment, me.token());
  }

  HttpResponse<String> edit(Member me, UUID comment, long version, String text) {
    return send(
        "PUT",
        COMMENTS + "/" + comment,
        me.token(),
        "{\"version\":%d,\"text\":%s}".formatted(version, json.writeValueAsString(text)));
  }

  HttpResponse<String> remove(Member me, UUID comment) {
    return call("DELETE", COMMENTS + "/" + comment, me.token());
  }

  HttpResponse<String> commenting(Member me, UUID post, boolean open) {
    return send(
        "PUT", POSTS + "/" + post + "/commenting", me.token(), "{\"open\":" + open + "}");
  }

  /** Kéo hết mọi trang, trả mã theo thứ tự nhận. */
  List<UUID> all(Member me, String path) {
    var ids = new ArrayList<UUID>();
    String cursor = null;
    do {
      var response = call("GET", path + (cursor == null ? "" : "&cursor=" + cursor), me.token());
      if (response.statusCode() != 200) {
        throw new AssertionError(response.statusCode() + " " + response.body());
      }
      var page = body(response);
      ids.addAll(ids(page));
      cursor = page.path("nextCursor").isNull() ? null : page.path("nextCursor").asString();
    } while (cursor != null);
    return ids;
  }

  static List<UUID> ids(JsonNode page) {
    var ids = new ArrayList<UUID>();
    page.path("items").forEach(it -> ids.add(UUID.fromString(it.path("id").asString())));
    return ids;
  }

  long rows(UUID post) {
    return jdbc.queryForObject(
        "select count(*) from post_comments where post_id = ?", Long.class, post);
  }

  int commentCount(UUID post) {
    return jdbc.queryForObject("select comment_count from posts where id = ?", Integer.class, post);
  }

  /** Câu trả lời không còn gốc, và gốc đếm sai số câu trả lời. */
  long brokenBranches(UUID post) {
    return jdbc.queryForObject(
        "select (select count(*) from post_comments c where c.post_id = ? and c.root_id is not null"
            + " and not exists (select 1 from post_comments r where r.id = c.root_id))"
            + " + (select count(*) from post_comments r where r.post_id = ? and r.reply_count <>"
            + " (select count(*) from post_comments c where c.root_id = r.id))",
        Long.class,
        post,
        post);
  }
}
