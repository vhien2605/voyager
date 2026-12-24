package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** TC-004: đọc trang, kéo ngược và con trỏ Đã nhận. */
class ReadMessagesIntegrationTest extends ApiTestSupport {

  private Chat history() {
    var chat = chat();
    for (int i = 1; i <= 120; i++) {
      assertThat(post(i % 2 == 0 ? chat.a() : chat.b(), chat.id(), "tin " + i).statusCode())
          .isEqualTo(201);
    }
    return chat;
  }

  private static List<Long> range(long from, long to) {
    return LongStream.rangeClosed(from, to).boxed().toList();
  }

  @Test
  void pagesInEveryDirectionCoverAllMessagesExactlyOnce() {
    var chat = history();

    var latest = body(read(chat.a(), chat.id(), ""));
    assertThat(seqs(latest)).isEqualTo(range(71, 120));
    assertThat(latest.path("lastSeq").asLong()).isEqualTo(120);
    var all = new ArrayList<>(seqs(latest));
    while (all.getFirst() > 1) {
      var page = body(read(chat.a(), chat.id(), "?before=" + all.getFirst()));
      assertThat(page.path("lastSeq").asLong()).isEqualTo(120);
      all.addAll(0, seqs(page));
    }
    assertThat(all).isEqualTo(range(1, 120));

    assertThat(seqs(body(read(chat.a(), chat.id(), "?after=70")))).isEqualTo(range(71, 120));
    assertThat(seqs(body(read(chat.a(), chat.id(), "?after=60&size=10")))).isEqualTo(range(61, 70));
    assertThat(seqs(body(read(chat.a(), chat.id(), "?before=61&size=1")))).containsExactly(60L);
    assertThat(seqs(body(read(chat.a(), chat.id(), "?size=1")))).containsExactly(120L);
    assertThat(seqs(body(read(chat.a(), chat.id(), "?around=3")))).isEqualTo(range(1, 50));
    assertThat(seqs(body(read(chat.a(), chat.id(), "?around=60&size=10"))))
        .isEqualTo(range(55, 64));
    assertThat(seqs(body(read(chat.a(), chat.id(), "?around=120&size=50"))))
        .isEqualTo(range(95, 120));
    assertThat(seqs(body(read(chat.a(), chat.id(), "?before=1")))).isEmpty();

    for (var beyond : List.of("?after=120", "?after=999999", "?around=999999", "?before=999999")) {
      var page = read(chat.a(), chat.id(), beyond);
      assertThat(page.statusCode()).isEqualTo(200);
      assertThat(body(page).path("lastSeq").asLong()).isEqualTo(120);
      if (!beyond.startsWith("?before")) {
        assertThat(seqs(body(page))).isEmpty();
      }
    }
  }

  @Test
  void badPagesAreRefused() {
    var chat = chat();

    for (var query :
        List.of(
            "?size=0",
            "?size=51",
            "?size=-1",
            "?before=5&after=1",
            "?after=1&around=2",
            "?before=5&around=2",
            "?before=0",
            "?after=-3",
            "?around=0",
            "?before=x",
            "?size=1.5")) {
      var response = read(chat.a(), chat.id(), query);
      assertThat(response.statusCode()).as(query).isEqualTo(400);
      assertThat(code(response)).isEqualTo("VALIDATION_FAILED");
    }
    for (var seq : List.of("0", "-1", "x")) {
      var response = call("GET", BASE + "/" + chat.id() + "/messages/" + seq, chat.a().token());
      assertThat(response.statusCode()).as(seq).isEqualTo(400);
      assertThat(code(response)).isEqualTo("VALIDATION_FAILED");
    }
  }

  @Test
  void aPageNamesItsSendersAndShowsClientIdsOnlyToTheirSender() {
    var chat = chat();
    var mine = UUID.randomUUID();
    post(chat.a(), chat.id(), mine, "của An");
    post(chat.a(), chat.id(), "của An nữa");
    post(chat.b(), chat.id(), "của Bình");

    var page = body(read(chat.a(), chat.id(), ""));

    assertThat(page.path("people").valueStream().map(it -> it.path("displayName").asString()))
        .containsExactlyInAnyOrder("An", "Bình");
    assertThat(page.path("items").get(0).path("clientMessageId").asString())
        .isEqualTo(mine.toString());
    assertThat(page.path("items").get(2).has("clientMessageId")).isFalse();
    var theirs = call("GET", BASE + "/" + chat.id() + "/messages/1", chat.b().token());
    assertThat(theirs.statusCode()).isEqualTo(200);
    assertThat(body(theirs).path("text").asString()).isEqualTo("của An");
    assertThat(body(theirs).has("clientMessageId")).isFalse();
    var own = call("GET", BASE + "/" + chat.id() + "/messages/1", chat.a().token());
    assertThat(body(own)).isEqualTo(page.path("items").get(0));
  }

  @Test
  void readingMovesDeliveredForwardOnlyAndLeavesRead() {
    var chat = chat();
    for (int i = 0; i < 5; i++) {
      post(chat.a(), chat.id(), "tin");
    }

    read(chat.b(), chat.id(), "?after=1&size=2");
    assertThat(pointers(chat.id(), chat.b())).containsExactly(3L, 0L);
    read(chat.b(), chat.id(), "?before=2");
    read(chat.b(), chat.id(), "?after=9");
    assertThat(pointers(chat.id(), chat.b())).containsExactly(3L, 0L);
    // Lấy một tin lẻ không phải đọc một trang.
    call("GET", BASE + "/" + chat.id() + "/messages/5", chat.b().token());
    assertThat(pointers(chat.id(), chat.b())).containsExactly(3L, 0L);
    read(chat.b(), chat.id(), "");
    assertThat(pointers(chat.id(), chat.b())).containsExactly(5L, 0L);
  }

  private List<Long> pointers(String conversation, Member who) {
    return jdbc.queryForObject(
        "select delivered_seq, read_seq from conversation_members"
            + " where conversation_id = ?::uuid and user_id = ?",
        (rs, i) -> List.of(rs.getLong(1), rs.getLong(2)),
        conversation,
        who.id());
  }

  @Test
  void parallelReadsOfDifferentPagesKeepTheHighestDelivered() throws Exception {
    for (int round = 0; round < 50; round++) {
      var chat = chat();
      for (int i = 0; i < 10; i++) {
        post(chat.a(), chat.id(), "tin");
      }
      List<Callable<HttpResponse<String>>> reads =
          Stream.of("?before=4", "?size=1", "?before=8", "?after=1&size=2", "?after=4&size=1")
              .<Callable<HttpResponse<String>>>map(q -> () -> read(chat.b(), chat.id(), q))
              .toList();

      assertThat(together(reads)).extracting(HttpResponse::statusCode).containsOnly(200);

      assertThat(pointers(chat.id(), chat.b())).as("vòng " + round).containsExactly(10L, 0L);
    }
  }

  @Test
  void unreadCountIsTheNumberOfConversationsWithSomethingAfterRead() {
    var chat = chat();
    var others =
        IntStream.range(0, 2)
            .mapToObj(
                i -> {
                  var other = member();
                  USERS.befriend(chat.a().id(), other.id());
                  var id = body(open(chat.a(), other.id())).path("id").asString();
                  post(other, id, "chào");
                  return id;
                })
            .toList();

    // Cuộc thứ ba chưa có tin nên không tính.
    assertThat(body(read(chat.a(), chat.id(), "")).path("unreadCount").asInt()).isEqualTo(2);
    post(chat.a(), others.getFirst(), "trả lời");
    assertThat(body(read(chat.a(), chat.id(), "")).path("unreadCount").asInt()).isEqualTo(1);
  }
}
