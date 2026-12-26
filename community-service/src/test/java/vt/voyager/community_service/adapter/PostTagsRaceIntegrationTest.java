package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** NFR-002 cho hashtag và người được nhắc: ghi song song, 50 lần mỗi ca, xét dòng trong database. */
class PostTagsRaceIntegrationTest extends TagTestSupport {
  private static final int ROUNDS = 50;

  @Test
  void tenSendsOfTheSamePostKeepOneSetOfRowsAndAnnounceOnce() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      var a = named("An");
      var b = named("Bình");
      USERS.befriend(a.id(), b.id());
      var draft = marked("@[1] #mot #hai", "PUBLIC", List.of(mention(1, b)));

      var responses =
          together(
              IntStream.range(0, 10)
                  .<Callable<HttpResponse<String>>>mapToObj(i -> () -> publish(a, draft))
                  .toList());

      assertThat(responses).as("lần " + round).allMatch(it -> it.statusCode() < 300);
      var post = id(responses.getFirst());
      assertThat(tagRows(post)).containsExactly("hai", "mot");
      assertThat(mentionRows(post)).containsExactly(row(1, b));
    }
  }

  @Test
  void theRowsOfTwoSavesOfTheSameVersionAreThoseOfTheWinner() throws Exception {
    var a = named("An");
    var b = named("Bình");
    var c = named("Cường");
    USERS.befriend(a.id(), b.id());
    USERS.befriend(a.id(), c.id());
    for (int round = 0; round < ROUNDS; round++) {
      var post = id(publish(a, "bản đầu #cu"));
      var one = change(1, "@[1] #may1", "PUBLIC");
      one.put("mentions", List.of(mention(1, b)));
      var two = change(1, "@[2] #may2", "PUBLIC");
      two.put("mentions", List.of(mention(2, c)));

      var responses =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> edit(a, post, one), () -> edit(a, post, two)));

      assertThat(responses.stream().map(HttpResponse::statusCode).sorted().toList())
          .as("lần " + round)
          .containsExactly(200, 409);
      boolean first = responses.get(0).statusCode() == 200;
      assertThat(tagRows(post)).containsExactly(first ? "may1" : "may2");
      assertThat(mentionRows(post)).containsExactly(first ? row(1, b) : row(2, c));
      jdbc.update("delete from post_sends where author_id = ?", a.id());
    }
  }

  @Test
  void editingWhileDeletingLeavesNoRowBehind() throws Exception {
    var a = named("An");
    var b = named("Bình");
    USERS.befriend(a.id(), b.id());
    for (int round = 0; round < ROUNDS; round++) {
      var post = id(publish(a, "bản đầu #cu"));
      var change = change(1, "@[1] #moi", "PUBLIC");
      change.put("mentions", List.of(mention(1, b)));

      var responses =
          together(
              List.<Callable<HttpResponse<String>>>of(
                  () -> edit(a, post, change), () -> delete(a, post)));

      assertThat(responses.get(0).statusCode()).as("lần " + round).isIn(200, 404);
      assertThat(responses.get(1).statusCode()).isEqualTo(204);
      assertThat(tagRows(post)).as("lần " + round).isEmpty();
      assertThat(mentionRows(post)).as("lần " + round).isEmpty();
      jdbc.update("delete from post_sends where author_id = ?", a.id());
    }
  }
}
