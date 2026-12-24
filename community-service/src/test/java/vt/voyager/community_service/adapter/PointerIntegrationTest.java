package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;

/** TC-012, EC-010: con trỏ không lùi, kể cả khi ghi song song. */
class PointerIntegrationTest extends ApiTestSupport {
  private static final int ROUNDS = 50;

  private Chat twelveMessages() {
    var chat = chat();
    for (int i = 0; i < 12; i++) {
      assertThat(post(chat.a(), chat.id(), "tin " + i).statusCode()).isEqualTo(201);
    }
    return chat;
  }

  private static void assertStatuses(List<HttpResponse<String>> answers, int... expected) {
    assertThat(answers.stream().mapToInt(HttpResponse::statusCode).toArray()).isEqualTo(expected);
  }

  @Test
  void readFiveAndReadNineTogetherAlwaysEndAtNine() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      var chat = twelveMessages();

      var answers =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> markRead(chat.b(), chat.id(), 9),
                  () -> markRead(chat.b(), chat.id(), 5)));

      assertStatuses(answers, 204, 204);
      assertThat(pointers(chat.b(), chat.id())).as("vòng " + round).containsExactly(9L, 9L);
    }
  }

  @Test
  void readingAPageAndReadingTogetherKeepBothPointers() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      var chat = twelveMessages();

      var answers =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> read(chat.b(), chat.id(), ""), () -> markRead(chat.b(), chat.id(), 9)));

      assertStatuses(answers, 200, 204);
      assertThat(pointers(chat.b(), chat.id())).as("vòng " + round).containsExactly(12L, 9L);
    }
  }

  @Test
  void twoTabsListingWhileTwentyConversationsGetAMessageNeverDeadlock() throws Exception {
    var me = member();
    var chats = new ArrayList<Chat>();
    for (int i = 0; i < 20; i++) {
      var peer = member();
      USERS.befriend(me.id(), peer.id());
      var id = body(open(me, peer.id())).path("id").asString();
      post(peer, id, "đầu");
      markRead(me, id, 1);
      chats.add(new Chat(peer, me, id));
    }
    for (int round = 0; round < ROUNDS; round++) {
      var calls = new ArrayList<Callable<HttpResponse<String>>>();
      calls.add(() -> list(me, ""));
      calls.add(() -> list(me, ""));
      chats.forEach(it -> calls.add(() -> post(it.a(), it.id(), "nữa")));

      var answers = together(calls);

      assertThat(answers.subList(0, 2))
          .as("vòng " + round)
          .extracting(HttpResponse::statusCode)
          .containsOnly(200);
      assertThat(answers.subList(2, 22))
          .as("vòng " + round)
          .extracting(HttpResponse::statusCode)
          .containsOnly(201);
      // Đầu vòng đã nhận tới round + 1; hai tab có thể kịp hoặc chưa kịp thấy tin mới.
      for (var it : chats) {
        assertThat(pointers(me, it.id()).getFirst())
            .as("vòng " + round)
            .isBetween(round + 1L, round + 2L);
      }
      assertThat(list(me, "").statusCode()).isEqualTo(200);
      for (var it : chats) {
        assertThat(pointers(me, it.id())).as("vòng " + round).containsExactly(round + 2L, 1L);
      }
    }
  }

  @Test
  void readingBeyondTheNewestCountsAsTheNewestAndTheNextMessageIsUnread() {
    var chat = twelveMessages();

    assertThat(markRead(chat.b(), chat.id(), 999).statusCode()).isEqualTo(204);

    assertThat(pointers(chat.b(), chat.id())).containsExactly(12L, 12L);
    assertThat(unread(chat.b())).isZero();
    post(chat.a(), chat.id(), "mười ba");
    assertThat(unread(chat.b())).isEqualTo(1);
    assertThat(body(list(chat.b(), "")).path("items").get(0).path("unread").asBoolean()).isTrue();
  }

  @Test
  void anOlderNumberChangesNothing() {
    var chat = twelveMessages();
    markRead(chat.b(), chat.id(), 9);

    var response = markRead(chat.b(), chat.id(), 3);

    assertThat(response.statusCode()).isEqualTo(204);
    assertThat(response.body()).isEmpty();
    assertThat(pointers(chat.b(), chat.id())).containsExactly(9L, 9L);
  }

  @Test
  void muteReadAndAPageReadOfTheSameMemberAllSurvive() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      var chat = twelveMessages();

      var answers =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> mute(chat.b(), chat.id(), true),
                  () -> markRead(chat.b(), chat.id(), 9),
                  () -> read(chat.b(), chat.id(), "")));

      assertStatuses(answers, 204, 204, 200);
      assertThat(pointers(chat.b(), chat.id())).as("vòng " + round).containsExactly(12L, 9L);
      assertThat(body(view(chat.b(), chat.id())).path("muted").asBoolean()).isTrue();
    }
  }

  @Test
  void openingWhileMessagesArriveNeverShowsAPointerAboveLastSeq() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      var chat = chat();
      var calls = new ArrayList<Callable<List<HttpResponse<String>>>>();
      calls.add(
          () -> {
            var sent = new ArrayList<HttpResponse<String>>();
            for (int i = 0; i < 4; i++) {
              sent.add(post(chat.a(), chat.id(), "tin " + i));
            }
            return sent;
          });
      for (int reader = 0; reader < 3; reader++) {
        calls.add(
            () -> {
              var seen = new ArrayList<HttpResponse<String>>();
              for (int i = 0; i < 6; i++) {
                seen.add(view(chat.b(), chat.id()));
              }
              return seen;
            });
      }

      var answers = together(calls);

      for (var response : answers.subList(1, 4).stream().flatMap(List::stream).toList()) {
        var conversation = body(response);
        long last = conversation.path("lastSeq").asLong();
        conversation
            .path("members")
            .forEach(
                it -> assertThat(it.path("deliveredSeq").asLong()).isLessThanOrEqualTo(last));
      }
    }
  }
}
