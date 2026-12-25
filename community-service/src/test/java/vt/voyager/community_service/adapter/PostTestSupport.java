package vt.voyager.community_service.adapter;

import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.repository.PostRepository;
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
    return new Post(
        UUID.randomUUID(),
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
        0);
  }

  /** Lưu thẳng một bài: API đăng bài thuộc phần sau. */
  UUID stored(Member author, PostVisibility visibility) {
    var post = post(author.id(), visibility, false);
    posts.add(post);
    return post.id();
  }

  HttpResponse<String> view(Member me, UUID postId) {
    return call("GET", POSTS + "/" + postId, me.token());
  }
}
