package vt.voyager.community_service.adapter;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import tools.jackson.databind.JsonNode;
import vt.voyager.community_service.domain.value.PostVisibility;

/** Đăng bài chia sẻ, đọc thẻ bài và soi JSON thô cho các test chia sẻ. */
abstract class PostShareTestSupport extends PostTestSupport {
  static final String SECRET_NAME = "Tác Giả Gốc";
  static final String SECRET_TEXT = "BÍ MẬT CỦA BÀI GỐC";

  /** Bài gốc có chữ riêng để tìm trong JSON thô. */
  UUID original(Member author, PostVisibility visibility) {
    var id = stored(author, visibility);
    jdbc.update("update posts set body = ? where id = ?", SECRET_TEXT, id);
    return id;
  }

  static Map<String, Object> sharing(UUID original, String text, String visibility) {
    var body = draft(UUID.randomUUID(), text, visibility);
    body.put("sharedPostId", original);
    return body;
  }

  HttpResponse<String> share(Member me, UUID original) {
    return publish(me, sharing(original, "lời của người chia sẻ", "PUBLIC"));
  }

  UUID id(HttpResponse<String> response) {
    org.assertj.core.api.Assertions.assertThat(response.statusCode())
        .as(response.body())
        .isBetween(200, 201);
    return UUID.fromString(body(response).path("id").asString());
  }

  UUID shared(Member me, UUID original) {
    return id(share(me, original));
  }

  HttpResponse<String> cards(Member me, Object... ids) {
    var query = java.util.Arrays.stream(ids).map(String::valueOf).collect(Collectors.joining(","));
    return call("GET", POSTS + "/cards?ids=" + query, me.token());
  }

  JsonNode card(Member me, UUID postId) {
    var response = cards(me, postId);
    org.assertj.core.api.Assertions.assertThat(response.statusCode()).isEqualTo(200);
    return body(response).path("items").get(0);
  }

  /** Không tên, username, mã người, chữ hay mã của bài gốc ở bất kỳ đâu trong JSON. */
  static void assertNothingOfTheOriginal(String raw, Member author, UUID original) {
    for (var secret :
        List.of(
            SECRET_NAME,
            SECRET_TEXT,
            "u_" + author.id().toString().substring(0, 8),
            author.id().toString(),
            original.toString())) {
      org.assertj.core.api.Assertions.assertThat(raw).doesNotContain(secret);
    }
  }

  int shareCount(UUID postId) {
    return jdbc.queryForObject("select share_count from posts where id = ?", Integer.class, postId);
  }

  long sharesOf(UUID original) {
    return jdbc.queryForObject(
        "select count(*) from posts where shared_post_id = ?", Long.class, original);
  }
}
