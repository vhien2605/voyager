package vt.voyager.community_service.adapter;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.UUID;

/** Gọi API cảm xúc và đọc số trong database. */
abstract class ReactionTestSupport extends PostTestSupport {

  static String reactionPath(UUID postId) {
    return POSTS + "/" + postId + "/reaction";
  }

  HttpResponse<String> react(Member me, UUID postId, String kind) {
    return send("PUT", reactionPath(postId), me.token(), "{\"kind\":\"" + kind + "\"}");
  }

  HttpResponse<String> unreact(Member me, UUID postId) {
    return call("DELETE", reactionPath(postId), me.token());
  }

  HttpResponse<String> reactors(Member me, UUID postId, String query) {
    return call("GET", POSTS + "/" + postId + "/reactions" + query, me.token());
  }

  long rows(UUID postId) {
    return jdbc.queryForObject(
        "select count(*) from reactions where target_id = ?", Long.class, postId);
  }

  /** Tổng sáu cột đếm của bài. */
  long counted(UUID postId) {
    return jdbc.queryForObject(
        "select like_count + love_count + haha_count + wow_count + sad_count + angry_count"
            + " from posts where id = ?",
        Long.class,
        postId);
  }

  /** Loại nào lệch giữa cột đếm và số dòng thật; rỗng là khớp. */
  String drift(UUID postId) {
    var wrong = new ArrayList<String>();
    for (var kind : new String[] {"LIKE", "LOVE", "HAHA", "WOW", "SAD", "ANGRY"}) {
      long column =
          jdbc.queryForObject(
              "select " + kind.toLowerCase() + "_count from posts where id = ?",
              Long.class,
              postId);
      long stored =
          jdbc.queryForObject(
              "select count(*) from reactions where target_id = ? and kind = ?",
              Long.class,
              postId,
              kind);
      if (column != stored) {
        wrong.add(kind + " cột " + column + " dòng " + stored);
      }
    }
    return String.join(", ", wrong);
  }

  long revision(UUID postId) {
    return jdbc.queryForObject("select revision from posts where id = ?", Long.class, postId);
  }
}
