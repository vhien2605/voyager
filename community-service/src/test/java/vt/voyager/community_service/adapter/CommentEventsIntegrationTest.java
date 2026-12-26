package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import vt.voyager.community_service.domain.value.PostVisibility;

/** TC-024: event gửi cho chuông, đọc từ một hàng đợi riêng của test. */
class CommentEventsIntegrationTest extends CommentTestSupport {
  private final String queue = "test.post." + UUID.randomUUID();
  private final List<JsonNode> seen = new ArrayList<>();

  @BeforeEach
  void listen() {
    rabbit.execute(
        channel -> {
          channel.exchangeDeclare("voyager.community", "topic", true);
          channel.queueDeclare(queue, false, false, false, null);
          channel.queueBind(queue, "voyager.community", "post.comment.#");
          return null;
        });
  }

  @AfterEach
  void stop() {
    rabbit.execute(channel -> channel.queueDelete(queue));
  }

  @Test
  void eachPersonIsToldOnceForTheRightReason() {
    var d = named("Dung");
    var a = named("An");
    var b = named("Bình");
    var c = named("Chi");
    var post = openPost(d);

    var root = said(a, post, null, "gốc");
    assertThat(notices(root)).isEqualTo(Map.of(d.id(), "COMMENT"));
    var ofB = said(b, post, root, "B trả lời A");
    assertThat(notices(ofB)).isEqualTo(Map.of(a.id(), "REPLY", d.id(), "COMMENT"));
    var toB = said(c, post, ofB, "C trả lời B");
    assertThat(notices(toB))
        .isEqualTo(Map.of(b.id(), "REPLY", a.id(), "REPLY", d.id(), "COMMENT"));
    assertThat(notices(said(c, post, root, "C trả lời A")))
        .isEqualTo(Map.of(a.id(), "REPLY", d.id(), "COMMENT"));
    assertThat(notices(said(d, post, root, "chủ bài trả lời")))
        .isEqualTo(Map.of(a.id(), "REPLY"));
    assertThat(notices(said(a, post, root, "A tự trả lời"))).isEqualTo(Map.of(d.id(), "COMMENT"));

    var payload = payload("post.comment.created", toB);
    assertThat(payload.propertyNames())
        .containsExactlyInAnyOrder("postId", "commentId", "rootId", "actorId", "notices");
    assertThat(payload.path("postId").asString()).isEqualTo(post.toString());
    assertThat(payload.path("rootId").asString()).isEqualTo(root.toString());
    assertThat(payload.path("actorId").asString()).isEqualTo(c.id().toString());
    assertThat(payload("post.comment.created", root).path("rootId").isNull()).isTrue();
  }

  @Test
  void nobodyWhoIsBlockedLockedOrShutOutIsTold() {
    var d = named("Dung");
    var a = named("An");
    var b = named("Bình");
    var c = named("Chi");
    var e = named("Khoá");
    USERS.befriend(d.id(), a.id());
    USERS.befriend(d.id(), b.id());
    USERS.befriend(d.id(), c.id());
    USERS.befriend(d.id(), e.id());
    var post = stored(d, PostVisibility.FRIENDS);
    var root = said(a, post, null, "gốc");
    var ofB = said(b, post, root, "B");
    var ofE = said(e, post, root, "E");

    // B vừa chặn C, phần nhớ của C còn cũ nên C vẫn trả lời được: B không được báo.
    said(c, post, root, "làm ấm phần nhớ của C");
    USERS.block(b.id(), c.id());
    forgetCircles(b);
    assertThat(notices(said(c, post, ofB, "x")))
        .isEqualTo(Map.of(a.id(), "REPLY", d.id(), "COMMENT"));
    // A thôi là bạn chủ bài: không xem được bài nữa nên không được báo.
    USERS.unfriend(d.id(), a.id());
    forgetCircles(a, d);
    assertThat(notices(said(c, post, root, "y"))).isEqualTo(Map.of(d.id(), "COMMENT"));
    // Người bị khoá: nhánh của họ không còn để trả lời, và họ không có trong danh sách nào.
    USERS.lock(e.id());
    redis.delete("community:user-summary:" + e.id());
    assertThat(comment(c, post, UUID.randomUUID(), ofE, "z").statusCode()).isEqualTo(404);
  }

  /** Người đang chặn nhau với người viết gốc không thấy cả nhánh, nên không được báo. */
  @Test
  void somebodyWhoCannotSeeTheBranchIsNotTold() {
    var d = named("Dung");
    var a = named("An");
    var b = named("Bình");
    var c = named("Chi");
    var post = openPost(d);
    var root = said(a, post, null, "gốc");
    var ofB = said(b, post, root, "B");
    USERS.block(a.id(), b.id());
    forgetCircles(a, b);

    assertThat(notices(said(c, post, ofB, "x")))
        .isEqualTo(Map.of(a.id(), "REPLY", d.id(), "COMMENT"));
  }

  @Test
  void deletingSendsTheIdsOfEveryRowFiveHundredAtATime() {
    var a = named("An");
    var post = openPost(a);
    var root = said(a, post, null, "gốc");
    jdbc.update(
        "insert into post_comments (id, post_id, root_id, author_id, client_comment_id, body,"
            + " created_at) select gen_random_uuid(), ?, ?, ?, gen_random_uuid(), 'x', now()"
            + " from generate_series(1, 1000)",
        post,
        root,
        a.id());
    jdbc.update("update posts set comment_count = 1001 where id = ?", post);

    assertThat(remove(a, root).statusCode()).isEqualTo(204);

    await(() -> deletedIds(post).size() == 1001);
    assertThat(deletedIds(post)).contains(root.toString());
    assertThat(events("post.comment.deleted", post))
        .extracting(it -> it.path("commentIds").size())
        .containsExactlyInAnyOrder(500, 500, 1);
    assertThat(commentCount(post)).isZero();
  }

  private Set<String> deletedIds(UUID post) {
    var ids = new HashSet<String>();
    events("post.comment.deleted", post)
        .forEach(it -> it.path("commentIds").forEach(id -> ids.add(id.asString())));
    return ids;
  }

  private List<JsonNode> events(String type, UUID post) {
    for (var message = rabbit.receive(queue); message != null; message = rabbit.receive(queue)) {
      seen.add(json.readTree(message.getBody()));
    }
    return seen.stream()
        .filter(it -> it.path("type").asString().equals(type))
        .map(it -> it.path("payload"))
        .filter(it -> it.path("postId").asString().equals(post.toString()))
        .toList();
  }

  private JsonNode payload(String type, UUID comment) {
    await(() -> find(type, comment) != null);
    return find(type, comment);
  }

  private JsonNode find(String type, UUID comment) {
    for (var message = rabbit.receive(queue); message != null; message = rabbit.receive(queue)) {
      seen.add(json.readTree(message.getBody()));
    }
    return seen.stream()
        .filter(it -> it.path("type").asString().equals(type))
        .map(it -> it.path("payload"))
        .filter(it -> it.path("commentId").asString().equals(comment.toString()))
        .findFirst()
        .orElse(null);
  }

  private Map<UUID, String> notices(UUID comment) {
    var notices = new LinkedHashMap<UUID, String>();
    for (var notice : payload("post.comment.created", comment).path("notices")) {
      var previous =
          notices.put(
              UUID.fromString(notice.path("recipientId").asString()),
              notice.path("reason").asString());
      assertThat(previous).as("một người chỉ một lần").isNull();
    }
    return notices;
  }

  private void forgetCircles(Member... members) {
    for (var member : members) {
      redis.delete("community:circle:" + member.id());
    }
  }
}
