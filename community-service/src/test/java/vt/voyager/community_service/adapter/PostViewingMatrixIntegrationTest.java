package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.PostVisibility;

/**
 * TC-004: mọi người xem trên mọi đường của API, với ba bài của A. Story sau thêm đường của mình vào
 * {@link #paths()}.
 */
class PostViewingMatrixIntegrationTest extends PostTestSupport {

  /** Ba chữ theo mức Công khai, Bạn bè, Chỉ mình tôi: F đủ quyền, R chỉ đọc, - không thấy. */
  private record Actor(String name, Member member, String expected) {}

  private record Path(
      String name, boolean writes, BiFunction<Member, UUID, HttpResponse<String>> call) {}

  /** Việc chỉ người đăng làm được. */
  private List<Path> authorPaths() {
    return List.of(
        new Path("sửa", true, (me, id) -> edit(me, id, change(1, "bị sửa", "PUBLIC"))),
        new Path("xoá", true, this::delete));
  }

  private List<Path> paths() {
    return List.of(
        new Path("GET bài", false, this::view),
        new Path("GET bình luận", false, this::rootComments),
        new Path("viết bình luận", true, this::writeComment),
        new Path("gợi ý người", false, this::people),
        new Path("chia sẻ", true, (me, id) -> publish(me, sharing(id))),
        new Path(
            "PUT cảm xúc",
            true,
            (me, id) ->
                send("PUT", POSTS + "/" + id + "/reaction", me.token(), "{\"kind\":\"LIKE\"}")),
        new Path(
            "DELETE cảm xúc",
            true,
            (me, id) -> call("DELETE", POSTS + "/" + id + "/reaction", me.token())),
        new Path(
            "GET người bày tỏ",
            false,
            (me, id) -> call("GET", POSTS + "/" + id + "/reactions", me.token())));
  }

  private HttpResponse<String> people(Member me, UUID post) {
    return send("POST", POSTS + "/" + post + "/people", me.token(), "{\"q\":\"\"}");
  }

  private HttpResponse<String> rootComments(Member me, UUID post) {
    return call("GET", POSTS + "/" + post + "/comments", me.token());
  }

  private HttpResponse<String> writeComment(Member me, UUID post) {
    return send(
        "POST",
        POSTS + "/" + post + "/comments",
        me.token(),
        "{\"clientCommentId\":\"" + UUID.randomUUID() + "\",\"text\":\"x\"}");
  }

  /** Đường gỡ của kiểm duyệt viên. */
  private List<Path> moderationPaths() {
    return List.of(
        new Path(
            "gỡ",
            true,
            (me, id) -> call("DELETE", "/api/moderation/posts/" + id, me.token())));
  }

  private static Map<String, Object> sharing(UUID id) {
    var body = draft(UUID.randomUUID(), "chia sẻ", "ONLY_ME");
    body.put("sharedPostId", id);
    return body;
  }

  private List<Actor> actors(Member a) {
    var friend = named("Bạn");
    var follower = named("Theo dõi");
    var both = named("Cả hai");
    var blocker = named("Đi chặn");
    var blocked = named("Bị chặn");
    var moderatorBlocked = moderator();
    var adminId = UUID.randomUUID();
    var admin =
        new Member(adminId, token(adminId, KEY, List.of("USER", "MODERATOR", "ADMIN"), 3600));
    USERS.befriend(a.id(), friend.id());
    USERS.follow(follower.id(), a.id());
    USERS.befriend(a.id(), both.id());
    USERS.follow(both.id(), a.id());
    USERS.block(blocker.id(), a.id());
    USERS.block(a.id(), blocked.id());
    USERS.block(a.id(), moderatorBlocked.id());
    return List.of(
        new Actor("chính mình", a, "FFF"),
        new Actor("bạn", friend, "FF-"),
        new Actor("chỉ theo dõi", follower, "F--"),
        new Actor("vừa bạn vừa theo dõi", both, "FF-"),
        new Actor("người lạ", named("Lạ"), "F--"),
        new Actor("đi chặn", blocker, "---"),
        new Actor("bị chặn", blocked, "---"),
        new Actor("kiểm duyệt viên", moderator(), "F--"),
        new Actor("kiểm duyệt viên đang bị chặn", moderatorBlocked, "R--"),
        new Actor("quản trị viên", admin, "F--"));
  }

  @Test
  void onlyTheAllowedCellsHaveThePostAndTheRestLookLikeAnUnknownId() {
    var a = named("An");
    var ids = new LinkedHashMap<PostVisibility, UUID>();
    for (var visibility : PostVisibility.values()) {
      ids.put(visibility, stored(a, visibility));
    }

    var actors = actors(a);
    var wrong = new ArrayList<String>();
    for (var path : paths()) {
      for (var actor : actors) {
        var unknown = path.call().apply(actor.member(), UUID.randomUUID());
        assertThat(unknown.statusCode()).isEqualTo(404);
        assertThat(code(unknown)).isEqualTo("POST_UNAVAILABLE");
        for (var post : ids.entrySet()) {
          char cell = actor.expected().charAt(post.getKey().ordinal());
          boolean allowed = path.writes() ? cell == 'F' : cell != '-';
          var response = path.call().apply(actor.member(), post.getValue());
          var where = path.name() + ", " + actor.name() + ", " + post.getKey();
          if (allowed) {
            if (response.statusCode() >= 300
                // Chỉ thân của bài mang readOnly; việc nó luôn có mặt được test ở dưới.
                || !path.writes()
                    && body(response).has("readOnly")
                    && body(response).path("readOnly").asBoolean() != (cell == 'R')) {
              wrong.add(where + ": " + response.statusCode() + " " + response.body());
            }
          } else if (response.statusCode() != 404 || !response.body().equals(unknown.body())) {
            wrong.add(where + ": " + response.statusCode() + " " + response.body());
          }
        }
      }
    }
    assertThat(wrong).isEmpty();
  }

  /** Nửa danh sách của TC-004: bảng tin và trang cá nhân chỉ có đúng những bài được xem. */
  @Test
  void theListsHoldOnlyTheAllowedPosts() {
    var a = named("An");
    var ids = new LinkedHashMap<PostVisibility, UUID>();
    for (var visibility : PostVisibility.values()) {
      ids.put(visibility, stored(a, visibility));
    }
    var oldest = posts.find(new PostId(ids.get(PostVisibility.PUBLIC))).orElseThrow().createdAt();
    var unknown = view(a, UUID.randomUUID());

    var wrong = new ArrayList<String>();
    for (var actor : actors(a)) {
      var me = actor.member();
      // Danh sách không bỏ qua việc chặn nhau cho kiểm duyệt viên.
      var allowed = new ArrayList<UUID>();
      for (var post : ids.entrySet()) {
        if (actor.expected().charAt(post.getKey().ordinal()) == 'F') {
          allowed.add(post.getValue());
        }
      }
      var feed = listed("/api/feed?size=20", me, oldest).stream().filter(ids::containsValue);
      var found = feed.toList();
      if (found.size() != allowed.size() || !found.containsAll(allowed)) {
        wrong.add("bảng tin, " + actor.name() + ": " + found);
      }
      var page = call("GET", POSTS + "?authorId=" + a.id(), me.token());
      if (actor.expected().equals("---") || actor.expected().startsWith("R")) {
        if (page.statusCode() != 404 || !page.body().equals(unknown.body())) {
          wrong.add("trang cá nhân, " + actor.name() + ": " + page.statusCode());
        }
      } else {
        var own = listed(POSTS + "?authorId=" + a.id(), me, oldest);
        if (own.size() != allowed.size() || !own.containsAll(allowed)) {
          wrong.add("trang cá nhân, " + actor.name() + ": " + own);
        }
      }
    }
    assertThat(wrong).isEmpty();
  }

  /** Mọi mã bài của một danh sách, đọc tới khi hết hoặc đã qua {@code until}. */
  private List<UUID> listed(String path, Member me, Instant until) {
    var found = new ArrayList<UUID>();
    String cursor = null;
    boolean older = false;
    do {
      var response =
          call(
              "GET",
              cursor == null
                  ? path
                  : path + (path.contains("?") ? "&" : "?") + "cursor=" + cursor,
              me.token());
      assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
      var body = body(response);
      for (var item : body.path("items")) {
        found.add(UUID.fromString(item.path("id").asString()));
        // Phần PUBLIC bắt đầu lại từ bài mới nhất, nên chỉ dừng sớm ở phần đó.
        older =
            body.path("section").asString("").equals("PUBLIC")
                && Instant.parse(item.path("createdAt").asString()).isBefore(until);
      }
      var next = body.path("nextCursor");
      cursor = next.isNull() || older ? null : next.asString();
    } while (cursor != null);
    return found;
  }

  /** 404 trước 403: ai đủ quyền tương tác mà không phải người đăng thì 403, còn lại 404. */
  @Test
  void editingAndDeletingAreRefusedToEveryoneButTheAuthorWithoutChangingAnything() {
    var a = named("An");
    var ids = new LinkedHashMap<PostVisibility, UUID>();
    for (var visibility : PostVisibility.values()) {
      ids.put(visibility, stored(a, visibility));
    }
    var rows = jdbc.queryForList("select * from posts where author_id = ? order by id", a.id());

    var actors = actors(a).stream().filter(it -> !it.name().equals("chính mình")).toList();
    var wrong = new ArrayList<String>();
    for (var path : authorPaths()) {
      for (var actor : actors) {
        var unknown = path.call().apply(actor.member(), UUID.randomUUID());
        assertThat(unknown.statusCode()).isEqualTo(404);
        assertThat(code(unknown)).isEqualTo("POST_UNAVAILABLE");
        for (var post : ids.entrySet()) {
          boolean full = actor.expected().charAt(post.getKey().ordinal()) == 'F';
          var response = path.call().apply(actor.member(), post.getValue());
          if (full
              ? response.statusCode() != 403 || !code(response).equals("NOT_POST_AUTHOR")
              : !response.body().equals(unknown.body())) {
            wrong.add(
                path.name() + ", " + actor.name() + ", " + post.getKey() + ": " + response.body());
          }
        }
      }
    }

    assertThat(wrong).isEmpty();
    assertThat(jdbc.queryForList("select * from posts where author_id = ? order by id", a.id()))
        .isEqualTo(rows);
  }

  /** Kiểm duyệt viên gỡ được đúng những bài mình đọc được, kể cả bài chỉ đọc; còn lại như mã lạ. */
  @Test
  void moderatorsRemoveWhatTheyMayReadAndNothingElse() {
    var a = named("An");
    var actors = actors(a);
    var moderators =
        actors.stream()
            .filter(it -> it.name().startsWith("kiểm duyệt viên") || it.name().startsWith("quản trị"))
            .toList();
    assertThat(moderators).hasSize(3);
    var wrong = new ArrayList<String>();
    for (var actor : moderators) {
      var unknown =
          moderationPaths().getFirst().call().apply(actor.member(), UUID.randomUUID());
      assertThat(unknown.statusCode()).isEqualTo(404);
      for (var visibility : PostVisibility.values()) {
        var response =
            moderationPaths().getFirst().call().apply(actor.member(), stored(a, visibility));
        boolean allowed = actor.expected().charAt(visibility.ordinal()) != '-';
        if (allowed
            ? response.statusCode() != 204
            : response.statusCode() != 404 || !response.body().equals(unknown.body())) {
          wrong.add(actor.name() + ", " + visibility + ": " + response.statusCode());
        }
      }
    }
    assertThat(wrong).isEmpty();
    // Ba người đều chỉ đọc được bài Công khai.
    assertThat(postsOf(a)).isEqualTo(6);
  }

  /** Gỡ bình luận theo đúng quyền đọc bình luận đó; không được thì như mã lạ. */
  @Test
  void moderatorsRemoveTheCommentsTheyMayReadAndNoOther() {
    var a = named("An");
    var moderators =
        actors(a).stream()
            .filter(it -> it.name().startsWith("kiểm duyệt viên") || it.name().startsWith("quản trị"))
            .toList();
    var wrong = new ArrayList<String>();
    for (var actor : moderators) {
      var unknown = removeComment(actor.member(), UUID.randomUUID());
      assertThat(unknown.statusCode()).isEqualTo(404);
      assertThat(code(unknown)).isEqualTo("COMMENT_UNAVAILABLE");
      for (var visibility : PostVisibility.values()) {
        var written = writeComment(a, stored(a, visibility));
        var response =
            removeComment(
                actor.member(), UUID.fromString(body(written).path("id").asString()));
        boolean allowed = actor.expected().charAt(visibility.ordinal()) != '-';
        if (allowed
            ? response.statusCode() != 204
            : response.statusCode() != 404 || !response.body().equals(unknown.body())) {
          wrong.add(actor.name() + ", " + visibility + ": " + response.statusCode());
        }
      }
    }
    assertThat(wrong).isEmpty();
  }

  /** Ba đường cảm xúc của bình luận; mã ở đây là mã bình luận. */
  private List<Path> commentReactionPaths() {
    return List.of(
        new Path(
            "PUT cảm xúc bình luận",
            true,
            (me, id) ->
                send(
                    "PUT",
                    "/api/comments/" + id + "/reaction",
                    me.token(),
                    "{\"kind\":\"LIKE\"}")),
        new Path(
            "DELETE cảm xúc bình luận",
            true,
            (me, id) -> call("DELETE", "/api/comments/" + id + "/reaction", me.token())),
        new Path(
            "GET người bày tỏ bình luận",
            false,
            (me, id) -> call("GET", "/api/comments/" + id + "/reactions", me.token())));
  }

  @Test
  void theReactionsOfACommentFollowTheRightOfItsPost() {
    var a = named("An");
    var ids = new LinkedHashMap<PostVisibility, UUID>();
    for (var visibility : PostVisibility.values()) {
      var comment = UUID.randomUUID();
      jdbc.update(
          "insert into post_comments (id, post_id, author_id, client_comment_id, body,"
              + " created_at) values (?, ?, ?, gen_random_uuid(), 'x', now())",
          comment,
          stored(a, visibility),
          a.id());
      ids.put(visibility, comment);
    }

    var actors = actors(a);
    var wrong = new ArrayList<String>();
    for (var path : commentReactionPaths()) {
      for (var actor : actors) {
        var unknown = path.call().apply(actor.member(), UUID.randomUUID());
        assertThat(code(unknown)).isEqualTo("COMMENT_UNAVAILABLE");
        for (var comment : ids.entrySet()) {
          char cell = actor.expected().charAt(comment.getKey().ordinal());
          boolean allowed = path.writes() ? cell == 'F' : cell != '-';
          var response = path.call().apply(actor.member(), comment.getValue());
          if (allowed
              ? response.statusCode() != 200
              : response.statusCode() != 404 || !response.body().equals(unknown.body())) {
            wrong.add(
                path.name() + ", " + actor.name() + ", " + comment.getKey() + ": "
                    + response.statusCode() + " " + response.body());
          }
        }
      }
    }
    assertThat(wrong).isEmpty();
  }

  private HttpResponse<String> removeComment(Member me, UUID comment) {
    return call("DELETE", "/api/moderation/comments/" + comment, me.token());
  }

  @Test
  void serviceTokensAnonymousAndRevokedSessionsAreRefused() {
    var a = named("An");
    var id = stored(a, PostVisibility.PUBLIC);
    var revoked = UUID.randomUUID();
    redis.opsForValue().set("revoked:sid:bai-viet", "1");

    var lists =
        List.of(
            new Path("bảng tin", false, (me, post) -> call("GET", "/api/feed", me.token())),
            new Path(
                "trang cá nhân",
                false,
                (me, post) -> call("GET", POSTS + "?authorId=" + a.id(), me.token())));
    for (var path :
        Stream.of(
                paths(), authorPaths(), moderationPaths(), lists, commentReactionPaths()).flatMap(List::stream).toList()) {
      var service =
          path.call().apply(new Member(revoked, serviceToken("ai.tools.read")), id);
      var internal =
          path.call().apply(new Member(revoked, serviceToken("social.internal.read")), id);
      var anonymous = path.call().apply(new Member(revoked, null), id);
      var loggedOut =
          path.call().apply(new Member(revoked, sessionToken(revoked, "bai-viet")), id);

      assertThat(List.of(service.statusCode(), internal.statusCode())).containsOnly(403);
      assertThat(List.of(anonymous.statusCode(), loggedOut.statusCode())).containsOnly(401);
      assertThat(List.of(service, internal, anonymous, loggedOut))
          .noneMatch(it -> it.body().contains("bài PUBLIC"));
    }
  }

  @Test
  void theAnswerCarriesEveryFieldOfTheContract() {
    var a = named("An");
    var id = stored(a, PostVisibility.FRIENDS);

    var post = body(view(a, id));

    assertThat(post.propertyNames())
        .containsExactlyInAnyOrder(
            "id", "author", "text", "visibility", "createdAt", "editedAt", "version",
            "commentsOpen", "commentCount", "shareCount", "reactions", "attachments", "mentions",
            "sharedPost", "readOnly", "publishing");
    assertThat(post.path("id").asString()).isEqualTo(id.toString());
    assertThat(post.path("author").path("userId").asString()).isEqualTo(a.id().toString());
    assertThat(post.path("author").path("displayName").asString()).isEqualTo("An");
    assertThat(post.path("author").path("username").asString()).startsWith("u_");
    assertThat(post.path("author").path("avatar").path("url128").asString()).isEqualTo("/a/128");
    assertThat(post.path("text").asString()).isEqualTo("bài FRIENDS");
    assertThat(post.path("visibility").asString()).isEqualTo("FRIENDS");
    assertThat(post.path("createdAt").asString()).endsWith("Z");
    assertThat(post.path("editedAt").isNull()).isTrue();
    assertThat(post.path("sharedPost").isNull()).isTrue();
    assertThat(post.path("version").asInt()).isEqualTo(1);
    assertThat(post.path("commentsOpen").asBoolean()).isTrue();
    assertThat(post.path("readOnly").asBoolean()).isFalse();
    assertThat(post.path("commentCount").asInt(-1)).isZero();
    assertThat(post.path("shareCount").asInt(-1)).isZero();
    assertThat(post.path("attachments").isArray()).isTrue();
    assertThat(post.path("mentions").isArray()).isTrue();
    var reactions = post.path("reactions");
    assertThat(reactions.path("total").asInt(-1)).isZero();
    assertThat(reactions.path("mine").isNull()).isTrue();
    assertThat(reactions.path("counts").propertyNames())
        .containsExactly("LIKE", "LOVE", "HAHA", "WOW", "SAD", "ANGRY");
  }

  @Test
  void countersAndAClosedCommentBoxComeFromTheRow() {
    var a = named("An");
    var id = stored(a, PostVisibility.PUBLIC);
    jdbc.update(
        "update posts set like_count = 2, angry_count = 1, comment_count = 4, share_count = 5,"
            + " comments_open = false, version = 3, edited_at = now() where id = ?",
        id);

    var post = body(view(a, id));

    assertThat(post.path("reactions").path("total").asInt()).isEqualTo(3);
    assertThat(post.path("reactions").path("counts").path("LIKE").asInt()).isEqualTo(2);
    assertThat(post.path("reactions").path("counts").path("ANGRY").asInt()).isEqualTo(1);
    assertThat(post.path("commentCount").asInt()).isEqualTo(4);
    assertThat(post.path("shareCount").asInt()).isEqualTo(5);
    assertThat(post.path("commentsOpen").asBoolean()).isFalse();
    assertThat(post.path("version").asInt()).isEqualTo(3);
    assertThat(post.path("editedAt").asString()).endsWith("Z");
  }

  @Test
  void aLockedAuthorIsGoneForEveryoneElseAndBackWhenUnlocked() {
    var a = named("An");
    var viewer = named("Lạ");
    var id = stored(a, PostVisibility.PUBLIC);
    var unknown = view(viewer, UUID.randomUUID());
    USERS.lock(a.id());

    var locked = view(viewer, id);

    assertThat(locked.statusCode()).isEqualTo(404);
    assertThat(locked.body()).isEqualTo(unknown.body());
    USERS.unlock(a.id());
    redis.delete("community:user-summary:" + a.id());
    assertThat(view(viewer, id).statusCode()).isEqualTo(200);
  }

  /** Danh sách theo hashtag: chỉ người đủ quyền thấy; kiểm duyệt viên đang bị chặn cũng không. */
  @Test
  void theHashtagListHasExactlyTheAllowedCells() {
    var a = named("An");
    var tag = "matran" + UUID.randomUUID().toString().substring(0, 8);
    var ids = new LinkedHashMap<PostVisibility, UUID>();
    for (var visibility : PostVisibility.values()) {
      var created = publish(a, draft(UUID.randomUUID(), "#" + tag, visibility.name()));
      ids.put(visibility, UUID.fromString(body(created).path("id").asString()));
    }

    var wrong = new ArrayList<String>();
    for (var actor : actors(a)) {
      var response =
          send(
              "POST",
              "/api/hashtags/posts",
              actor.member().token(),
              "{\"tag\":\"" + tag + "\"}");
      for (var post : ids.entrySet()) {
        boolean listed = actor.expected().charAt(post.getKey().ordinal()) == 'F';
        if (response.statusCode() != 200
            || response.body().contains(post.getValue().toString()) != listed) {
          wrong.add(actor.name() + ", " + post.getKey() + ": " + response.body());
        }
      }
    }
    assertThat(wrong).isEmpty();
  }
}
