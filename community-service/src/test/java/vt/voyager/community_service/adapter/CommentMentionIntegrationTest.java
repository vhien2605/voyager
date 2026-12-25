package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import vt.voyager.community_service.domain.value.PostVisibility;

/** TC-024, TC-027, TC-028: phần bình luận, và danh sách người gợi ý khi gõ {@code @}. */
class CommentMentionIntegrationTest extends CommentMentionTestSupport {
  private static final String SOMEONE = "Người dùng Voyager";

  private final String tap = "test.post." + UUID.randomUUID();
  private final List<JsonNode> seen = new ArrayList<>();

  @BeforeEach
  void tap() {
    rabbit.execute(
        channel -> {
          channel.exchangeDeclare("voyager.community", "topic", true);
          channel.queueDeclare(tap, false, false, false, null);
          channel.queueBind(tap, "voyager.community", "post.#");
          return null;
        });
  }

  @AfterEach
  void untap() {
    rabbit.execute(channel -> channel.queueDelete(tap));
  }

  private List<JsonNode> events(String type, UUID comment) {
    for (var message = rabbit.receive(tap); message != null; message = rabbit.receive(tap)) {
      seen.add(json.readTree(message.getBody()));
    }
    return seen.stream()
        .filter(it -> it.path("type").asString().equals(type))
        .map(it -> it.path("payload"))
        .filter(it -> it.path("commentId").asString("").equals(comment.toString()))
        .toList();
  }

  private Map<UUID, String> notices(UUID comment) {
    await(() -> !events("post.comment.created", comment).isEmpty());
    var notices = new LinkedHashMap<UUID, String>();
    for (var notice : events("post.comment.created", comment).getFirst().path("notices")) {
      notices.put(
          UUID.fromString(notice.path("recipientId").asString()),
          notice.path("reason").asString());
    }
    return notices;
  }

  private static List<String> recipients(JsonNode payload) {
    var people = new ArrayList<String>();
    payload.path("recipientIds").forEach(it -> people.add(it.asString()));
    return people;
  }

  private JsonNode person(HttpResponse<String> response, int index) {
    return body(response).path("mentions").get(index).path("person");
  }

  private void assertInvalid(HttpResponse<String> response, String field) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
    assertThat(body(response).path("field").asString()).isEqualTo(field);
  }

  @Test
  void friendsTheAuthorAndCommentersMayBeMentionedTheOthersBecomePlainText() {
    var author = named("Chủ bài");
    var writer = named("Viết");
    var commenter = named("Đã bình luận");
    var friend = friend(writer, "Bạn");
    var stranger = named("Lạ");
    var blocked = named("Chặn");
    USERS.block(blocked.id(), writer.id());
    var post = openPost(author);
    said(commenter, post, null, "trước đó");

    var response =
        mentioning(
            writer,
            post,
            null,
            "@[1] @[2] @[3] @[4] @[5] @[6] #the",
            List.of(
                mention(1, author),
                mention(2, commenter),
                mention(3, friend),
                mention(4, stranger),
                mention(5, blocked),
                mention(6, writer)));
    var comment = created(response);

    assertThat(body(response).path("text").asString())
        .isEqualTo("@[1] @[2] @[3] Lạ " + SOMEONE + " Viết #the");
    assertThat(mentionRows(comment))
        .containsExactly(row(1, author), row(2, commenter), row(3, friend));
    assertThat(person(response, 1).path("displayName").asString()).isEqualTo("Đã bình luận");
    assertThat(response.body())
        .doesNotContain(stranger.id().toString(), blocked.id().toString(), "Chặn");
    // Mỗi người một thông báo, nhắc tên đứng trước bình luận.
    assertThat(notices(comment))
        .isEqualTo(
            Map.of(author.id(), "MENTION", commenter.id(), "MENTION", friend.id(), "MENTION"));
    // Dấu # trong bình luận là chữ thường.
    assertThat(
            jdbc.queryForObject(
                "select count(*) from post_hashtags where post_id = ?", Long.class, post))
        .isZero();
  }

  @Test
  void aCommenterWhoseCommentTheWriterCannotSeeMayNotBeMentioned() {
    var author = named("Chủ bài");
    var writer = named("Viết");
    var hidden = named("Bị ẩn");
    var post = openPost(author);
    said(hidden, post, null, "trước đó");
    USERS.block(author.id(), hidden.id());
    forget(author, hidden);

    var comment = created(mentioning(writer, post, null, "@[1]", List.of(mention(1, hidden))));

    assertThat(mentionRows(comment)).isEmpty();
  }

  @Test
  void aMentionCountsAsOneCharacterOfTheTwoThousand() {
    var author = named("An");
    var writer = named("Viết");
    var b = friend(writer, "Bình");
    var post = openPost(author);

    created(mentioning(writer, post, null, "x".repeat(1999) + "@[1]", List.of(mention(1, b))));
    assertInvalid(
        mentioning(writer, post, null, "x".repeat(2000) + "@[1]", List.of(mention(1, b))),
        "text");
    assertInvalid(
        mentioning(writer, post, null, "x".repeat(1997) + "@[1]", List.of()), "text");
    assertInvalid(
        mentioning(writer, post, null, "@[1] @[2]", List.of(mention(1, b), mention(2, b))),
        "mentions");
    var holes = new ArrayList<Object>();
    holes.add(null);
    assertInvalid(mentioning(writer, post, null, "x", holes), "mentions");
    var people = IntStream.rangeClosed(1, 21).mapToObj(i -> friend(writer, "Bạn " + i)).toList();
    assertInvalid(
        mentioning(
            writer,
            post,
            null,
            IntStream.rangeClosed(1, 21).mapToObj(i -> "@[" + i + "]").collect(Collectors.joining()),
            IntStream.rangeClosed(1, 21).mapToObj(i -> mention(i, people.get(i - 1))).toList()),
        "mentions");
    assertThat(rows(post)).isEqualTo(1);
  }

  @Test
  void aNewMentionInAReplyComesBeforeTheReply() {
    var d = named("Dung");
    var a = named("An");
    var c = named("Chi");
    var post = openPost(d);
    var root = said(a, post, null, "gốc");

    var reply = created(mentioning(c, post, root, "@[1] ơi", List.of(mention(1, a))));

    assertThat(notices(reply)).isEqualTo(Map.of(a.id(), "MENTION", d.id(), "COMMENT"));
  }

  @Test
  void editingKeepsTheSavedPeopleAndTellsOnlyTheNewOnesWhoMaySeeThePost() {
    var author = named("Chủ bài");
    var writer = friend(author, "Viết");
    var b = friend(writer, "Bình");
    USERS.befriend(author.id(), b.id());
    var outsider = friend(writer, "Ngoài");
    var d = friend(writer, "Dung");
    USERS.befriend(author.id(), d.id());
    var post = friendsPost(author);
    var comment = created(mentioning(writer, post, null, "chào @[1]", List.of(mention(1, b))));
    USERS.unfriend(writer.id(), b.id());
    forget(writer, b);

    var typo = edit(writer, comment, 1, "chào bạn @[1]");
    assertThat(typo.statusCode()).as(typo.body()).isEqualTo(200);
    assertThat(person(typo, 0).path("userId").asString()).isEqualTo(b.id().toString());

    var more =
        rewrite(
            writer,
            comment,
            2,
            "@[1] @[2] @[3]",
            List.of(mention(2, d), mention(3, outsider)));
    assertThat(more.statusCode()).as(more.body()).isEqualTo(200);
    assertThat(mentionRows(comment)).containsExactly(row(1, b), row(2, d), row(3, outsider));
    await(() -> !events("post.mentioned", comment).isEmpty());
    pause(300);
    var sent = events("post.mentioned", comment);
    assertThat(sent).hasSize(1);
    assertThat(sent.getFirst().path("postId").asString()).isEqualTo(post.toString());
    assertThat(sent.getFirst().path("actorId").asString()).isEqualTo(writer.id().toString());
    assertThat(recipients(sent.getFirst())).containsExactly(d.id().toString());

    var removed = edit(writer, comment, 3, "chỉ còn @[2]");
    assertThat(removed.statusCode()).isEqualTo(200);
    assertThat(mentionRows(comment)).containsExactly(row(2, d));
  }

  @Test
  void somebodyBlockedWithTheReaderOrLockedIsNotThereAtAll() {
    var author = named("Chủ bài");
    var writer = named("Viết");
    var b = friend(writer, "Bình");
    var reader = named("Cường");
    USERS.block(reader.id(), b.id());
    var post = openPost(author);
    var client = created(mentioning(writer, post, null, "@[1]", List.of(mention(1, b))));

    for (var response : List.of(one(reader, client), roots(reader, post, ""))) {
      assertThat(response.statusCode()).isEqualTo(200);
      assertThat(response.body())
          .contains("\"mentions\":[{\"number\":1,\"person\":null}]")
          .doesNotContain(b.id().toString(), "Bình");
    }
    assertThat(one(author, client).body()).contains("Bình");

    USERS.block(b.id(), writer.id());
    forget(writer, b);
    var own = one(writer, client);
    assertThat(own.body())
        .contains("\"person\":null")
        .doesNotContain(b.id().toString(), "Bình");
    var saved = edit(writer, client, 1, "vẫn @[1]");
    assertThat(saved.statusCode()).as(saved.body()).isEqualTo(200);
    assertThat(saved.body()).doesNotContain(b.id().toString(), "Bình");
    assertThat(mentionRows(client)).containsExactly(row(1, b));

    USERS.lock(b.id());
    forget(b);
    assertThat(one(author, client).body())
        .contains("\"person\":null")
        .doesNotContain(b.id().toString(), "Bình");
  }

  @Test
  void deletingACommentABranchOrThePostTakesItsMentionsAway() {
    var author = named("Chủ bài");
    var writer = named("Viết");
    var b = friend(writer, "Bình");
    var post = openPost(author);
    var root = created(mentioning(writer, post, null, "@[1]", List.of(mention(1, b))));
    var reply = created(mentioning(writer, post, root, "@[1]", List.of(mention(1, b))));
    var other = created(mentioning(writer, post, null, "@[1]", List.of(mention(1, b))));
    var lone = created(mentioning(writer, post, other, "@[1]", List.of(mention(1, b))));

    assertThat(remove(writer, lone).statusCode()).isEqualTo(204);
    assertThat(mentionRows(lone)).isEmpty();
    assertThat(mentionRows(other)).hasSize(1);

    assertThat(remove(writer, root).statusCode()).isEqualTo(204);
    assertThat(mentionRows(root)).isEmpty();
    assertThat(mentionRows(reply)).isEmpty();
    assertThat(mentionRows(other)).hasSize(1);

    assertThat(delete(author, post).statusCode()).isEqualTo(204);
    assertThat(mentionRows(other)).isEmpty();
  }

  @Test
  void theAuthorEditingAPostMayMentionThoseWhoseCommentTheySee() {
    var author = named("Chủ bài");
    var commenter = named("Đã bình luận");
    var hidden = named("Bị ẩn");
    var post = id(publish(author, "bài"));
    said(commenter, post, null, "một");
    said(hidden, post, null, "hai");
    USERS.block(hidden.id(), author.id());
    forget(author, hidden);

    var body = change(1, "@[1] @[2]", "PUBLIC");
    body.put("mentions", List.of(mention(1, commenter), mention(2, hidden)));
    var edited = edit(author, post, body);

    assertThat(edited.statusCode()).as(edited.body()).isEqualTo(200);
    assertThat(mentionRows(post)).containsExactly(row(1, commenter));
  }

  private static UUID id(HttpResponse<String> response) {
    return UUID.fromString(
        tools.jackson.databind.json.JsonMapper.shared()
            .readTree(response.body())
            .path("id")
            .asString());
  }

  private HttpResponse<String> people(Member me, UUID post, String q) {
    var body = new LinkedHashMap<String, Object>();
    body.put("q", q);
    return send("POST", POSTS + "/" + post + "/people", me.token(), json.writeValueAsString(body));
  }

  private List<String> names(HttpResponse<String> response) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    var names = new ArrayList<String>();
    body(response)
        .path("items")
        .forEach(it -> names.add(it.path("displayName").asString()));
    return names;
  }

  @Test
  void theSuggestedPeopleAreTheAuthorAndVisibleCommentersNewestFirst() {
    var author = named("Đặng Chủ");
    var me = named("Tôi");
    var first = named("Một");
    var second = named("Hai");
    var blocked = named("Chặn");
    var locked = named("Khoá");
    var post = openPost(author);
    said(first, post, null, "1");
    said(second, post, null, "2");
    said(blocked, post, null, "3");
    said(locked, post, null, "4");
    said(me, post, null, "5");
    said(first, post, null, "6");
    said(author, post, null, "7");
    USERS.block(me.id(), blocked.id());
    USERS.lock(locked.id());
    forget(me, blocked, locked);

    assertThat(names(people(me, post, ""))).containsExactly("Đặng Chủ", "Một", "Hai");
    assertThat(names(people(me, post, null))).hasSize(3);
    assertThat(names(people(me, post, "DANG c"))).containsExactly("Đặng Chủ");
    assertThat(names(people(me, post, "mot"))).containsExactly("Một");
    assertThat(names(people(me, post, "u_" + second.id().toString().substring(0, 8))))
        .containsExactly("Hai");
    assertThat(names(people(me, post, "không ai"))).isEmpty();
    assertThat(body(people(me, post, "mot")).path("items").get(0).path("userId").asString())
        .isEqualTo(first.id().toString());
    assertInvalid(people(me, post, "a".repeat(101)), "q");
    assertThat(people(me, post, "a".repeat(100)).statusCode()).isEqualTo(200);
  }

  @Test
  void theSuggestionsStopAtTwentyPeopleAndTheTwoHundredNewestComments() {
    var author = named("Chủ");
    var me = named("Tôi");
    var post = openPost(author);
    var old = named("Cũ");
    said(old, post, null, "cũ nhất");
    var last = named("Mới");
    var filler = named("Đông");
    jdbc.update(
        "insert into post_comments (id, post_id, author_id, client_comment_id, body, created_at)"
            + " select gen_random_uuid(), ?, ?, gen_random_uuid(), 'x', now() + i * interval '1 ms'"
            + " from generate_series(1, 199) i",
        post,
        filler.id());

    assertThat(names(people(me, post, ""))).containsExactly("Chủ", "Đông", "Cũ");
    jdbc.update(
        "insert into post_comments (id, post_id, author_id, client_comment_id, body, created_at)"
            + " values (gen_random_uuid(), ?, ?, gen_random_uuid(), 'x', now() + interval '1 s')",
        post,
        last.id());
    assertThat(names(people(me, post, ""))).containsExactly("Chủ", "Mới", "Đông");

    var many = openPost(author);
    for (int i = 0; i < 22; i++) {
      said(named("Người " + i), many, null, "x");
    }
    assertThat(names(people(me, many, ""))).hasSize(20).startsWith("Chủ", "Người 21");
  }

  @Test
  void thePostMustBeOpenToTheCaller() {
    var author = named("Chủ");
    var stranger = named("Lạ");
    var post = stored(author, PostVisibility.ONLY_ME);

    var refused = people(stranger, post, "");

    assertThat(refused.statusCode()).isEqualTo(404);
    assertThat(refused.body()).isEqualTo(people(stranger, UUID.randomUUID(), "").body());
  }
}
