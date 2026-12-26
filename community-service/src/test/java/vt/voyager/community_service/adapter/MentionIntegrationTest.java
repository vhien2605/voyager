package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vt.voyager.community_service.adapter.inbound.facade.PublishingFacade;
import tools.jackson.databind.JsonNode;

/** TC-028 và phần nhắc tên của TC-024: trong bài viết. */
class MentionIntegrationTest extends TagTestSupport {
  private static final String SOMEONE = "Người dùng Voyager";

  @Autowired PublishingFacade answers;

  private final String tap = "test.post." + UUID.randomUUID();
  private final List<JsonNode> seen = new ArrayList<>();

  @BeforeEach
  void tap() {
    rabbit.execute(
        channel -> {
          channel.exchangeDeclare("voyager.community", "topic", true);
          channel.queueDeclare(tap, false, false, false, null);
          channel.queueBind(tap, "voyager.community", "post.mentioned");
          return null;
        });
  }

  @AfterEach
  void untap() {
    rabbit.execute(channel -> channel.queueDelete(tap));
  }

  private List<JsonNode> events(UUID post) {
    for (var message = rabbit.receive(tap); message != null; message = rabbit.receive(tap)) {
      seen.add(json.readTree(message.getBody()));
    }
    return seen.stream()
        .filter(it -> it.path("payload").path("postId").asString("").equals(post.toString()))
        .toList();
  }

  /** Người được báo của từng event, theo thứ tự tới. */
  private List<List<UUID>> notified(UUID post) {
    return events(post).stream()
        .map(
            event -> {
              var people = new ArrayList<UUID>();
              event
                  .path("payload")
                  .path("recipientIds")
                  .forEach(it -> people.add(UUID.fromString(it.asString())));
              return List.<UUID>copyOf(people);
            })
        .toList();
  }

  private Member friend(Member of, String name) {
    var friend = named(name);
    USERS.befriend(of.id(), friend.id());
    return friend;
  }

  private UUID written(Member me, Map<String, Object> body) {
    var response = publish(me, body);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    return id(response);
  }

  private JsonNode person(HttpResponse<String> response, int index) {
    return body(response).path("mentions").get(index).path("person");
  }

  private void forget(Member who) {
    redis.delete("community:user-summary:" + who.id());
  }

  private void forgetCircle(Member who) {
    var keys = redis.keys("community:*" + who.id() + "*");
    redis.delete(keys);
  }

  private void assertInvalid(HttpResponse<String> response, String field) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
    assertThat(code(response)).isEqualTo("VALIDATION_FAILED");
    if (field != null) {
      assertThat(body(response).path("field").asString()).isEqualTo(field);
    }
  }

  @Test
  void onlyFriendsAndTheWriterBecomeLinksTheOthersBecomeTheirPlainName() {
    var a = named("An");
    var b = friend(a, "Bình");
    var stranger = named("Lạ");
    var blocked = named("Chặn");
    USERS.block(blocked.id(), a.id());
    var locked = friend(a, "Khoá");
    USERS.lock(locked.id());

    var response =
        publish(
            a,
            marked(
                "@[1], @[2], @[3], @[4], @[5] @[5] và @[7]",
                "PUBLIC",
                List.of(
                    mention(1, b),
                    mention(2, stranger),
                    mention(3, blocked),
                    mention(4, locked),
                    mention(5, a),
                    mention(6, friend(a, "Không có trong chữ")))));

    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    var post = id(response);
    assertThat(body(response).path("text").asString())
        .isEqualTo("@[1], Lạ, " + SOMEONE + ", " + SOMEONE + ", @[5] @[5] và @[7]");
    assertThat(body(response).path("mentions").size()).isEqualTo(2);
    assertThat(person(response, 0).path("userId").asString()).isEqualTo(b.id().toString());
    assertThat(person(response, 0).path("displayName").asString()).isEqualTo("Bình");
    assertThat(body(response).path("mentions").get(1).path("number").asInt()).isEqualTo(5);
    assertThat(mentionRows(post)).containsExactly(row(1, b), row(5, a));
    assertThat(response.body())
        .doesNotContain(
            stranger.id().toString(), blocked.id().toString(), locked.id().toString(), "Chặn");
    await(() -> !events(post).isEmpty());
    pause(300);
    assertThat(notified(post)).containsExactly(List.of(b.id()));
    var event = events(post).getFirst();
    assertThat(event.path("type").asString()).isEqualTo("post.mentioned");
    assertThat(event.path("payload").propertyNames())
        .containsExactlyInAnyOrder("postId", "commentId", "actorId", "recipientIds");
    assertThat(event.path("payload").path("commentId").isNull()).isTrue();
    assertThat(event.path("payload").path("actorId").asString()).isEqualTo(a.id().toString());
    assertThat(event.toString()).doesNotContain("Bình");
  }

  @Test
  void brokenListsAreRefusedAndNothingIsSaved() {
    var a = named("An");
    var b = friend(a, "Bình");

    assertInvalid(
        publish(a, marked("@[1] @[2]", "PUBLIC", List.of(mention(1, b), mention(2, b)))),
        "mentions");
    assertInvalid(publish(a, marked("@[1]", "PUBLIC", List.of(mention(1, null)))), "mentions");
    assertInvalid(publish(a, marked("@[0]", "PUBLIC", List.of(mention(0, b)))), "mentions");
    var holes = new ArrayList<Object>();
    holes.add(null);
    assertInvalid(publish(a, marked("x", "PUBLIC", holes)), "mentions");
    assertInvalid(publish(a, marked("@[1]", "PUBLIC", List.of(mention(1, "hỏng")))), null);
    assertThat(postsOf(a) + sends(a)).isZero();
  }

  @Test
  void twentyPeopleAreSavedAndTwentyOneAreNot() {
    var a = named("An");
    var people = IntStream.rangeClosed(1, 21).mapToObj(i -> friend(a, "Bạn " + i)).toList();
    var text =
        IntStream.rangeClosed(1, 21).mapToObj(i -> "@[" + i + "]").collect(Collectors.joining());
    var mentions =
        IntStream.rangeClosed(1, 21).mapToObj(i -> mention(i, people.get(i - 1))).toList();

    assertInvalid(publish(a, marked(text, "PUBLIC", mentions)), "mentions");
    var post =
        written(
            a, marked(text.replace("@[21]", ""), "PUBLIC", mentions.subList(0, 20)));

    assertThat(mentionRows(post)).hasSize(20);
    assertThat(postsOf(a)).isEqualTo(1);
    await(() -> !events(post).isEmpty());
    assertThat(notified(post).getFirst()).hasSize(20);
  }

  @Test
  void aMentionCountsAsOneCharacterOfTheFiveThousand() {
    var a = named("An");
    var b = friend(a, "Bình");
    var stranger = named("Người rất lạ");

    var fits = publish(a, marked("x".repeat(4999) + "@[1]", "PUBLIC", List.of(mention(1, b))));
    assertThat(fits.statusCode()).as(fits.body()).isEqualTo(201);
    assertInvalid(
        publish(a, marked("x".repeat(5000) + "@[1]", "PUBLIC", List.of(mention(1, b)))), "text");
    // Chỗ không được nhắc là chữ thường, nên tên thế vào tính đủ độ dài.
    assertInvalid(
        publish(a, marked("x".repeat(4999) + "@[1]", "PUBLIC", List.of(mention(1, stranger)))),
        "text");
    // Số không có người là chữ thường: bốn ký tự.
    assertInvalid(publish(a, marked("x".repeat(4997) + "@[1]", "PUBLIC", List.of())), "text");
    assertThat(postsOf(a)).isEqualTo(1);

    var post = id(fits);
    var edited = edit(a, post, change(1, "y".repeat(4999) + "@[1]", "PUBLIC"));
    assertThat(edited.statusCode()).as(edited.body()).isEqualTo(200);
  }

  @Test
  void aReaderSeesThePresentNameAndNothingAtAllOfAPersonTheyAreBlockedWithOrALockedOne() {
    var a = named("An");
    var b = friend(a, "Bình");
    var c = named("Cường");
    USERS.block(c.id(), b.id());
    var post = written(a, marked("chào @[1]", "PUBLIC", List.of(mention(1, b))));
    USERS.name(b.id(), "Bình Mới");
    forget(b);

    assertThat(person(view(a, post), 0).path("displayName").asString()).isEqualTo("Bình Mới");
    var forC = view(c, post);
    assertThat(forC.statusCode()).isEqualTo(200);
    assertThat(body(forC).path("mentions").size()).isEqualTo(1);
    assertThat(person(forC, 0).isNull()).isTrue();
    assertThat(forC.body()).doesNotContain(b.id().toString(), "Bình", "u_" + b.id().toString());

    USERS.lock(b.id());
    forget(b);
    var locked = view(a, post);
    assertThat(person(locked, 0).isNull()).isTrue();
    assertThat(locked.body()).doesNotContain(b.id().toString(), "Bình");
  }

  @Test
  void editingKeepsTheSavedPeopleWithoutAnyCheckAndNotifiesOnlyTheNewOnes() {
    var a = named("An");
    var b = friend(a, "Bình");
    var d = friend(a, "Dung");
    var post = written(a, marked("chào @[1]", "PUBLIC", List.of(mention(1, b))));
    await(() -> events(post).size() == 1);
    USERS.unfriend(a.id(), b.id());
    forgetCircle(a);

    var typo = edit(a, post, change(1, "chào bạn @[1]", "PUBLIC"));
    assertThat(typo.statusCode()).as(typo.body()).isEqualTo(200);
    assertThat(person(typo, 0).path("userId").asString()).isEqualTo(b.id().toString());

    // Gửi lại đúng số đã lưu, kèm người mới.
    var more = change(2, "@[1] và @[2]", "PUBLIC");
    more.put("mentions", List.of(mention(1, b), mention(2, d)));
    assertThat(edit(a, post, more).statusCode()).isEqualTo(200);
    assertThat(mentionRows(post)).containsExactly(row(1, b), row(2, d));
    await(() -> events(post).size() == 2);
    pause(300);
    assertThat(notified(post)).containsExactly(List.of(b.id()), List.of(d.id()));

    var removed = edit(a, post, change(3, "chỉ còn @[2]", "PUBLIC"));
    assertThat(body(removed).path("mentions").size()).isEqualTo(1);
    assertThat(mentionRows(post)).containsExactly(row(2, d));

    // Số đã mất rồi gõ lại bằng tay thì không còn người.
    edit(a, post, change(4, "@[1] @[2]", "PUBLIC"));
    assertThat(mentionRows(post)).containsExactly(row(2, d));
    pause(300);
    assertThat(notified(post)).hasSize(2);

    delete(a, post);
    assertThat(mentionRows(post)).isEmpty();
  }

  @Test
  void savingWhileBlockedKeepsThePersonForEveryoneElse() {
    var a = named("An");
    var b = friend(a, "Bình");
    var d = named("Dung");
    var post = written(a, marked("chào @[1]", "PUBLIC", List.of(mention(1, b))));
    USERS.block(a.id(), b.id());
    forgetCircle(a);

    var saved = edit(a, post, change(1, "chào nhé @[1]", "PUBLIC"));

    assertThat(saved.statusCode()).as(saved.body()).isEqualTo(200);
    assertThat(person(saved, 0).isNull()).isTrue();
    assertThat(saved.body()).doesNotContain(b.id().toString(), "Bình");
    assertThat(person(view(d, post), 0).path("displayName").asString()).isEqualTo("Bình");
    USERS.befriend(a.id(), b.id());
    forgetCircle(a);
    assertThat(person(view(a, post), 0).path("userId").asString()).isEqualTo(b.id().toString());
  }

  @Test
  void nobodyWhoCannotSeeThePostIsNotified() {
    var a = named("An");
    var b = friend(a, "Bình");

    var hidden = written(a, marked("@[1]", "ONLY_ME", List.of(mention(1, b))));
    var shown = written(a, marked("@[1]", "FRIENDS", List.of(mention(1, b))));

    assertThat(mentionRows(hidden)).containsExactly(row(1, b));
    await(() -> !events(shown).isEmpty());
    assertThat(notified(shown)).containsExactly(List.of(b.id()));
    assertThat(events(hidden)).isEmpty();
  }

  @Test
  void aPostThatCannotBeAnnouncedDoesNotGoLive() {
    // Báo người được nhắc lúc bài hiện ra (N28), nên lỗi ghi event chặn việc cho bài hiện.
    indexAnswers = false;
    var a = named("An");
    var b = friend(a, "Bình");
    jdbc.execute(
        "create function refuse_mention_event() returns trigger language plpgsql as"
            + " $$ begin raise exception 'test'; end $$");
    jdbc.execute(
        "create trigger refuse_mention_event before insert on outbox_events for each row"
            + " when (new.payload like '%"
            + a.id()
            + "%') execute function refuse_mention_event()");
    try {
      var post = written(a, marked("@[1] #thenay", "PUBLIC", List.of(mention(1, b))));

      assertThatThrownBy(() -> answers.answer(post, 1, true)).hasMessageContaining("test");
    } finally {
      jdbc.execute("drop trigger refuse_mention_event on outbox_events");
      jdbc.execute("drop function refuse_mention_event");
    }
    assertThat(
            jdbc.queryForObject(
                "select count(*) from posts where author_id = ? and published", Long.class, a.id()))
        .isZero();
  }

  @Test
  void aPageCarriesTheMentionsOfEachOfItsPosts() {
    var a = named("An");
    var b = friend(a, "Bình");
    var d = friend(a, "Dung");
    var tag = "trang" + UUID.randomUUID().toString().substring(0, 8);
    written(a, marked("@[1] #" + tag, "PUBLIC", List.of(mention(1, b))));
    written(a, marked("@[2] #" + tag, "PUBLIC", List.of(mention(2, d))));

    var items = body(tagged(a, tag)).path("items");

    assertThat(items.get(0).path("mentions").get(0).path("person").path("displayName").asString())
        .isEqualTo("Dung");
    assertThat(items.get(1).path("mentions").get(0).path("person").path("displayName").asString())
        .isEqualTo("Bình");
    assertThat(items.get(1).path("mentions").size()).isEqualTo(1);
  }
}
