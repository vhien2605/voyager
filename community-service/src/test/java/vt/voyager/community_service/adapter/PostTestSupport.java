package vt.voyager.community_service.adapter;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.repository.PostRepository;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.PostVisibility;
import vt.voyager.community_service.domain.value.ReactionCounts;
import vt.voyager.community_service.domain.value.UserId;

/** Người, bài và quan hệ cho các test về bài viết. */
abstract class PostTestSupport extends ApiTestSupport {
  static final String POSTS = "/api/posts";

  @Autowired PostRepository posts;

  /** Một người có tên trong user-service. */
  Member named(String name) {
    var member = member();
    USERS.name(member.id(), name);
    return member;
  }

  static Member moderator() {
    var id = UUID.randomUUID();
    return new Member(id, token(id, KEY, List.of("USER", "MODERATOR"), 3600));
  }

  static Post post(UUID author, PostVisibility visibility, boolean broken) {
    return Post.reconstitute(
        new PostId(UUID.randomUUID()),
        new UserId(author),
        UUID.randomUUID(),
        "bài " + visibility,
        visibility,
        null,
        true,
        broken,
        1,
        Instant.now().truncatedTo(ChronoUnit.MICROS),
        null,
        ReactionCounts.NONE,
        0,
        0,
        0, true, 1);
  }

  /** Lưu thẳng một bài: API đăng bài thuộc phần sau. */
  UUID stored(Member author, PostVisibility visibility) {
    var post = post(author.id(), visibility, false);
    posts.add(post);
    return post.id().value();
  }

  HttpResponse<String> view(Member me, UUID postId) {
    return call("GET", POSTS + "/" + postId, me.token());
  }

  /** Thân của yêu cầu đăng; test thêm hoặc đổi trường trước khi gửi. */
  static Map<String, Object> draft(UUID clientPostId, String text, String visibility) {
    var body = new LinkedHashMap<String, Object>();
    body.put("clientPostId", clientPostId);
    body.put("text", text);
    body.put("visibility", visibility);
    return body;
  }

  HttpResponse<String> publish(Member me, Map<String, Object> body) {
    return send("POST", POSTS, me.token(), json.writeValueAsString(body));
  }

  HttpResponse<String> publish(Member me, String text) {
    return publish(me, draft(UUID.randomUUID(), text, "PUBLIC"));
  }

  static Map<String, Object> change(long version, String text, String visibility) {
    var body = new LinkedHashMap<String, Object>();
    body.put("version", version);
    body.put("text", text);
    body.put("visibility", visibility);
    return body;
  }

  HttpResponse<String> edit(Member me, UUID postId, Map<String, Object> body) {
    return send("PUT", POSTS + "/" + postId, me.token(), json.writeValueAsString(body));
  }

  HttpResponse<String> delete(Member me, UUID postId) {
    return call("DELETE", POSTS + "/" + postId, me.token());
  }

  long postsOf(Member author) {
    return jdbc.queryForObject(
        "select count(*) from posts where author_id = ?", Long.class, author.id());
  }

  /** Ghi thẳng vào sổ lượt: {@code count} lần đăng cách đây {@code ago}. */
  void sent(Member author, int count, Duration ago) {
    jdbc.update(
        "insert into post_sends (author_id, sent_at)"
            + " select ?, ?::timestamptz from generate_series(1, ?)",
        author.id(),
        CLOCK.instant().minus(ago).toString(),
        count);
  }

  long sends(Member author) {
    return jdbc.queryForObject(
        "select count(*) from post_sends where author_id = ?", Long.class, author.id());
  }
}
