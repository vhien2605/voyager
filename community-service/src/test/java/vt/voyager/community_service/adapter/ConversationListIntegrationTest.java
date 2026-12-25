package vt.voyager.community_service.adapter;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntFunction;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import static org.assertj.core.api.Assertions.assertThat;
import tools.jackson.databind.JsonNode;
import vt.voyager.community_service.domain.repository.ConversationRepository;
import vt.voyager.community_service.domain.value.ConversationId;
import vt.voyager.community_service.domain.value.UserId;

/** TC-008: danh sách cuộc trò chuyện, số chưa đọc, tắt thông báo. */
class ConversationListIntegrationTest extends ApiTestSupport {

  @Autowired DataSource dataSource;
  @Autowired ConversationRepository repository;

  record Talk(Member peer, String id) {}

  /** Một bạn mới nhắn cho {@code me}; {@code text} null thì chưa có tin nào. */
  private Talk talk(Member me, String text) {
    var peer = member();
    USERS.befriend(me.id(), peer.id());
    USERS.name(peer.id(), "Bạn " + peer.id().toString().substring(0, 4));
    var id = body(open(me, peer.id())).path("id").asString();
    if (text != null) {
      assertThat(post(peer, id, text).statusCode()).isEqualTo(201);
    }
    return new Talk(peer, id);
  }

  private JsonNode page(Member me, String query) {
    var response = list(me, query);
    assertThat(response.statusCode()).isEqualTo(200);
    return body(response);
  }

  private static List<JsonNode> items(JsonNode page) {
    var items = new ArrayList<JsonNode>();
    page.path("items").forEach(items::add);
    return items;
  }

  private static JsonNode item(JsonNode page, String id) {
    return items(page).stream()
        .filter(it -> it.path("id").asString().equals(id))
        .findFirst()
        .orElseThrow();
  }

  private List<JsonNode> allPages(Member me, int size) {
    var all = new ArrayList<JsonNode>();
    String query = "?size=" + size;
    while (true) {
      var page = page(me, query);
      assertThat(items(page)).hasSizeLessThanOrEqualTo(size).isNotEmpty();
      all.addAll(items(page));
      if (page.path("nextCursor").isNull()) {
        return all;
      }
      query = "?size=" + size + "&cursor=" + page.path("nextCursor").asString();
    }
  }

  @Test
  void everyConversationWithAMessageAppearsOnceNewestFirstAcrossPages() {
    var me = member();
    var locked = member();
    USERS.befriend(me.id(), locked.id());
    USERS.name(locked.id(), "Bị khoá");
    var lockedChat = body(open(me, locked.id())).path("id").asString();
    post(locked, lockedChat, "từ người sẽ bị khoá");
    var talks = new ArrayList<Talk>();
    for (int i = 0; i < 44; i++) {
      talks.add(talk(me, "tin " + i));
    }
    var empty = talk(me, null);
    USERS.lock(locked.id());
    redis.delete("community:user-summary:" + locked.id());
    // Bảy cuộc cùng giờ, nằm vắt qua ranh giới trang: thứ tự giữa chúng theo id.
    for (var tied : talks.subList(20, 27)) {
      jdbc.update(
          "update conversations set last_message_at = '2026-01-01T00:00:00Z' where id = ?::uuid",
          tied.id());
      jdbc.update(
          "update messages set sent_at = '2026-01-01T00:00:00Z' where conversation_id = ?::uuid",
          tied.id());
    }

    var all = allPages(me, 20);

    var expected = new ArrayList<>(talks.stream().map(Talk::id).toList());
    expected.add(lockedChat);
    assertThat(all)
        .extracting(it -> it.path("id").asString())
        .containsExactlyInAnyOrderElementsOf(expected)
        .doesNotContain(empty.id());
    Comparator<JsonNode> newestFirst =
        Comparator.<JsonNode, Instant>comparing(
                it -> Instant.parse(it.path("lastMessage").path("sentAt").asString()))
            .thenComparing(it -> it.path("id").asString())
            .reversed();
    assertThat(all).isSortedAccordingTo(newestFirst);
    assertThat(allPages(me, 1)).isEqualTo(all);
    assertThat(items(page(me, ""))).hasSize(20);

    var first = item(page(me, "?size=20"), talks.getLast().id());
    assertThat(first.propertyNames())
        .containsExactlyInAnyOrder("id", "kind", "name", "peer", "lastMessage", "unread", "muted", "faces");
    assertThat(first.path("kind").asString()).isEqualTo("DIRECT");
    assertThat(first.path("name").isNull()).isTrue();
    assertThat(first.path("peer").path("userId").asString())
        .isEqualTo(talks.getLast().peer().id().toString());
    assertThat(first.path("peer").path("displayName").asString()).startsWith("Bạn ");
    assertThat(first.path("lastMessage").propertyNames())
        .containsExactlyInAnyOrder(
            "seq", "senderId", "kind", "text", "sentAt", "recalled", "attachment", "attachments",
            "system");
    assertThat(first.path("lastMessage").path("recalled").asBoolean(true)).isFalse();
    assertThat(first.path("lastMessage").path("text").asString()).isEqualTo("tin 43");
    var hidden =
        all.stream().filter(it -> it.path("id").asString().equals(lockedChat)).findFirst().get();
    assertThat(hidden.path("peer").path("userId").asString()).isEqualTo(locked.id().toString());
    assertThat(hidden.path("peer").path("displayName").isNull()).isTrue();
    assertThat(hidden.path("peer").path("avatar").path("url128").isNull()).isTrue();
  }

  @Test
  void aGroupHasANameAndNoPeer() {
    var me = member();
    var others = List.of(me, member(), member());
    var id = group(others);
    post(others.get(1), id, "chào nhóm");

    var item = item(page(me, ""), id);

    assertThat(item.path("kind").asString()).isEqualTo("GROUP");
    assertThat(item.path("name").asString()).isEqualTo("Nhóm");
    assertThat(item.path("peer").isNull()).isTrue();
    assertThat(items(page(me, ""))).hasSize(1);
  }

  @Test
  void aNewAccountHasAnEmptyListAndNothingUnread() {
    var me = member();

    var page = page(me, "");

    assertThat(items(page)).isEmpty();
    assertThat(page.path("nextCursor").isNull()).isTrue();
    assertThat(unread(me)).isZero();
  }

  @Test
  void sizesOutsideOneToTwentyAndCursorsNotIssuedHereAreRefused() {
    var me = member();
    talk(me, "một");
    talk(me, "hai");
    var cursor = page(me, "?size=1").path("nextCursor").asString();
    assertThat(cursor).matches("[A-Za-z0-9_-]+");

    for (var size : List.of("0", "21", "-1")) {
      var refused = list(me, "?size=" + size);
      assertThat(refused.statusCode()).isEqualTo(400);
      assertThat(code(refused)).isEqualTo("VALIDATION_FAILED");
      assertThat(body(refused).path("field").asString()).isEqualTo("size");
    }
    assertThat(code(list(me, "?size=abc"))).isEqualTo("VALIDATION_FAILED");
    var encoder = Base64.getUrlEncoder().withoutPadding();
    var broken = new ArrayList<String>();
    broken.add("");
    broken.add("linh-tinh");
    broken.add("%21%21%21");
    broken.add(cursor + "A");
    broken.add(cursor + "%3D%3D");
    broken.add(cursor.substring(0, cursor.length() - 4));
    for (var other :
        List.of(
            "xin chào",
            "1:2",
            "abc:" + UUID.randomUUID(),
            "1:" + UUID.randomUUID().toString().toUpperCase(),
            "+1:" + UUID.randomUUID(),
            Long.MAX_VALUE + ":" + UUID.randomUUID(),
            "-1:" + UUID.randomUUID())) {
      broken.add(encoder.encodeToString(other.getBytes(StandardCharsets.UTF_8)));
    }
    for (var value : broken) {
      var refused = list(me, "?cursor=" + value);
      assertThat(refused.statusCode()).as(value).isEqualTo(400);
      assertThat(body(refused).path("field").asString()).as(value).isEqualTo("cursor");
    }
  }

  @Test
  void mutedConversationsAreNotCountedButStillShowUnread() {
    var me = member();
    var talks = List.of(talk(me, "một"), talk(me, "hai"), talk(me, "ba"), talk(me, "bốn"));
    for (var it : talks) {
      assertThat(markRead(me, it.id(), 1).statusCode()).isEqualTo(204);
    }
    assertThat(unread(me)).isZero();
    for (var it : talks.subList(0, 3)) {
      post(it.peer(), it.id(), "tin mới");
    }

    assertThat(mute(me, talks.get(2).id(), true).statusCode()).isEqualTo(204);

    assertThat(unread(me)).isEqualTo(2);
    assertThat(body(read(me, talks.get(3).id(), "")).path("unreadCount").asInt()).isEqualTo(2);
    var page = page(me, "");
    for (var it : talks.subList(0, 3)) {
      assertThat(item(page, it.id()).path("unread").asBoolean()).isTrue();
    }
    assertThat(item(page, talks.get(3).id()).path("unread").asBoolean()).isFalse();
    assertThat(item(page, talks.get(2).id()).path("muted").asBoolean()).isTrue();
    assertThat(item(page, talks.get(0).id()).path("muted").asBoolean()).isFalse();
    assertThat(body(view(me, talks.get(2).id())).path("muted").asBoolean()).isTrue();

    markRead(me, talks.get(0).id(), 2);
    assertThat(unread(me)).isEqualTo(1);
    assertThat(mute(me, talks.get(2).id(), false).statusCode()).isEqualTo(204);
    assertThat(unread(me)).isEqualTo(2);
    assertThat(body(view(me, talks.get(2).id())).path("muted").asBoolean()).isFalse();
  }

  @Test
  void nobodyElseEverSeesMySetting() {
    var chat = chat();
    post(chat.a(), chat.id(), "chào");
    mute(chat.b(), chat.id(), true);

    var view = body(view(chat.a(), chat.id()));
    assertThat(view.path("muted").asBoolean()).isFalse();
    view.path("members").forEach(it -> assertThat(it.propertyNames()).doesNotContain("muted"));
    assertThat(item(page(chat.a(), ""), chat.id()).path("muted").asBoolean()).isFalse();
    assertThat(read(chat.a(), chat.id(), "").body()).doesNotContain("muted");
    assertThat(body(view(chat.b(), chat.id())).path("muted").asBoolean()).isTrue();
  }

  @Test
  void theListAnswersWithoutNamesWhenUserServiceIsDown() {
    var me = member();
    var talks = List.of(talk(me, "một"), talk(me, "hai"));
    talks.forEach(it -> redis.delete("community:user-summary:" + it.peer().id()));
    USERS.down = true;

    var page = page(me, "");

    assertThat(items(page)).hasSize(2);
    for (var it : items(page)) {
      assertThat(it.path("peer").path("userId").asString()).isNotEmpty();
      assertThat(it.path("peer").path("displayName").isNull()).isTrue();
      assertThat(it.path("lastMessage").path("text").asString()).isNotEmpty();
    }
  }

  @Test
  void theLastMessageIsCutToTwoHundredCodePoints() {
    var me = member();
    var talk = talk(me, "x".repeat(199) + "😀".repeat(1801));

    var text = item(page(me, ""), talk.id()).path("lastMessage").path("text").asString();

    assertThat(text).isEqualTo("x".repeat(199) + "😀");
  }

  @Test
  void listingMovesDeliveredOnlyOfWhatItReturns() {
    var me = member();
    var older = talk(me, "cũ");
    var newer = talk(me, "mới");

    page(me, "?size=1");

    assertThat(pointers(me, newer.id())).containsExactly(1L, 0L);
    assertThat(pointers(me, older.id())).containsExactly(0L, 0L);
    assertThat(pointers(newer.peer(), newer.id())).containsExactly(1L, 1L);
  }

  private Connection lockMember(Member member, String conversation) throws SQLException {
    var holder = dataSource.getConnection();
    holder.setAutoCommit(false);
    try (var lock =
        holder.prepareStatement(
            "select 1 from conversation_members where conversation_id = ?::uuid and user_id = ?"
                + " for update")) {
      lock.setString(1, conversation);
      lock.setObject(2, member.id());
      lock.executeQuery();
    }
    return holder;
  }

  private void awaitBlockedUpdate() {
    await(
        Duration.ofMillis(1500),
        () ->
            jdbc.queryForObject(
                    "select count(*) from pg_stat_activity where wait_event_type = 'Lock'"
                        + " and query like '%conversation_members%'",
                    Integer.class)
                > 0);
  }

  @Test
  void deliveredStopsAtTheMessageThatWasReturned() throws Exception {
    var me = member();
    var talk = talk(me, "một");
    CompletableFuture<HttpResponse<String>> listing;
    try (var holder = lockMember(me, talk.id())) {
      listing = CompletableFuture.supplyAsync(() -> list(me, ""));
      awaitBlockedUpdate();
      // Tin tới sau khi danh sách đã đọc xong, trước khi con trỏ được ghi.
      assertThat(post(talk.peer(), talk.id(), "hai").statusCode()).isEqualTo(201);
      holder.rollback();
    }

    assertThat(body(listing.get()).path("items").get(0).path("lastMessage").path("seq").asLong())
        .isEqualTo(1);
    assertThat(pointers(me, talk.id())).containsExactly(1L, 0L);
  }

  @Test
  void theBatchWritesTheGivenNumberNotTheNewestAndNeverGoesBack() {
    var me = member();
    var talk = talk(me, "một");
    post(talk.peer(), talk.id(), "hai");
    var reader = new UserId(me.id());
    var id = new ConversationId(UUID.fromString(talk.id()));

    assertThat(repository.markDelivered(reader, Map.of(id, 1L))).containsExactly(id);
    assertThat(pointers(me, talk.id())).containsExactly(1L, 0L);

    repository.markDelivered(reader, Map.of(id, 2L));
    assertThat(repository.markDelivered(reader, Map.of(id, 1L))).isEmpty();
    assertThat(pointers(me, talk.id())).containsExactly(2L, 0L);
  }

  @Test
  void theListLocksMemberRowsInConversationOrder() throws Exception {
    var me = member();
    var talks = new ArrayList<Talk>();
    for (int i = 0; i < 20; i++) {
      talks.add(talk(me, "tin " + i));
    }
    // uuid của PostgreSQL xếp như chuỗi hex, không như UUID.compareTo của Java.
    var ids = new ArrayList<>(talks.stream().map(Talk::id).toList());
    Collections.sort(ids);
    CompletableFuture<HttpResponse<String>> listing;
    try (var holder = lockMember(me, ids.getFirst())) {
      listing = CompletableFuture.supplyAsync(() -> list(me, ""));
      awaitBlockedUpdate();
      // Đang đợi dòng đầu tiên thì chưa được giữ dòng nào phía sau.
      var free =
          jdbc.queryForList(
              "select conversation_id from conversation_members where user_id = ?"
                  + " and conversation_id <> ?::uuid for update skip locked",
              me.id(),
              ids.getFirst());
      holder.rollback();
      assertThat(free).hasSize(19);
    }
    assertThat(listing.get().statusCode()).isEqualTo(200);
  }

  @Test
  void nothingIsWrittenWhenNothingMoves() throws Exception {
    var me = member();
    var talk = talk(me, "một");
    list(me, "");
    try (var holder = lockMember(me, talk.id())) {
      long started = System.nanoTime();
      assertThat(list(me, "").statusCode()).isEqualTo(200);
      assertThat(since(started)).isLessThan(Duration.ofSeconds(1));
      holder.rollback();
    }
  }

  @Test
  void readingAndCountingAreQuickWithFortyFiveConversations() {
    var me = member();
    var talks = new ArrayList<Talk>();
    for (int i = 0; i < 45; i++) {
      talks.add(talk(me, "tin " + i));
    }
    allPages(me, 20);

    measure("danh sách 20/45", i -> list(me, ""));
    measure("PUT read", i -> markRead(me, talks.get(i % 45).id(), 1));
    measure("unread-count", i -> call("GET", BASE + "/unread-count", me.token()));
  }

  private void measure(String what, IntFunction<HttpResponse<String>> call) {
    var taken = new ArrayList<Duration>();
    for (int i = 0; i < 40; i++) {
      long started = System.nanoTime();
      assertThat(call.apply(i).statusCode()).isLessThan(300);
      taken.add(since(started));
    }
    Collections.sort(taken);
    System.out.printf(
        "ĐO %s: p50 %s, p95 %s, max %s%n", what, taken.get(19), taken.get(37), taken.get(39));
    assertThat(taken.get(37)).as(what + ", p95 của NFR-003").isLessThan(Duration.ofSeconds(1));
  }
}
