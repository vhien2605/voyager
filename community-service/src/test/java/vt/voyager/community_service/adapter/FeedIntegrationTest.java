package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static vt.voyager.community_service.domain.value.PostVisibility.FRIENDS;
import static vt.voyager.community_service.domain.value.PostVisibility.ONLY_ME;
import static vt.voyager.community_service.domain.value.PostVisibility.PUBLIC;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** TC-008 (mức nhỏ): đúng bài, đúng thứ tự, không lặp, không sót. */
class FeedIntegrationTest extends FeedTestSupport {

  private void forgetCircle(Member me) {
    redis.delete("community:circle:" + me.id());
  }

  /** Theo dõi thêm người không đăng gì, để đi qua bước lọc trong các bài mới nhất. */
  private void followNobodies(Member me, int count) {
    for (int i = 0; i < count; i++) {
      USERS.follow(me.id(), UUID.randomUUID());
    }
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 300})
  void scrollingToTheEndShowsEveryPostOnceWhilePostsComeAndGo(int nobodies) {
    var me = named("Tôi");
    var friend = named("Bạn");
    var followed = named("Theo dõi");
    var stranger = named("Lạ");
    USERS.befriend(me.id(), friend.id());
    USERS.follow(me.id(), followed.id());
    followNobodies(me, nobodies);

    var circle = new ArrayList<UUID>();
    var others = new ArrayList<UUID>();
    for (int i = 0; i < 200; i++) {
      var author = i % 3 == 0 ? me : i % 3 == 1 ? friend : followed;
      // Bài của bạn xen mức Bạn bè; của mình xen mức Chỉ mình tôi và bài hỏng.
      var visibility = i % 3 == 1 && i % 2 == 0 ? FRIENDS : i % 3 == 0 && i % 2 == 0 ? ONLY_ME : PUBLIC;
      circle.add(written(author, visibility, 10 + i * 2, i % 30 == 0));
    }
    for (int i = 0; i < 50; i++) {
      others.add(written(stranger, PUBLIC, 11 + i * 8));
    }
    // Không ai trong số này được hiện.
    written(followed, FRIENDS, 13);
    written(followed, ONLY_ME, 15);
    written(friend, ONLY_ME, 17);
    written(friend, PUBLIC, 19, true);
    written(stranger, FRIENDS, 21);
    written(stranger, PUBLIC, 23, true);

    var first = page(feed(me, null, 10));
    for (int i = 0; i < 20; i++) {
      written(i % 2 == 0 ? friend : stranger, PUBLIC, -100 - i);
    }
    var deleted = new ArrayList<UUID>(circle.subList(150, 157));
    deleted.addAll(others.subList(40, 43));
    deleted.forEach(it -> jdbc.update("delete from posts where id = ?", it));
    var pages = new ArrayList<Page>();
    pages.add(first);
    pages.addAll(rest(me, first.next(), 10));

    circle.removeAll(deleted);
    others.removeAll(deleted);
    assertThat(ids(pages, "CIRCLE")).containsExactlyElementsOf(circle);
    // Bài thêm giữa chừng mới hơn chỗ đang đọc của phần CIRCLE; phần PUBLIC bắt đầu sau đó.
    var publicIds = ids(pages, "PUBLIC");
    assertThat(publicIds.stream().filter(others::contains).toList())
        .containsExactlyElementsOf(others);
    assertThat(publicIds).hasSize(others.size() + 10).doesNotHaveDuplicates();
    var sections = pages.stream().map(Page::section).toList();
    int border = sections.indexOf("PUBLIC");
    assertThat(sections.subList(0, border)).containsOnly("CIRCLE");
    assertThat(sections.subList(border, sections.size())).containsOnly("PUBLIC");
    assertThat(pages).allMatch(it -> !it.emptyCircle() && it.ids().size() <= 10);
  }

  @Test
  void postsOfTheSameInstantKeepOneOrderAcrossPages() {
    var me = named("Tôi");
    var friend = named("Bạn");
    var stranger = named("Lạ");
    USERS.befriend(me.id(), friend.id());
    var circle = new ArrayList<UUID>();
    var others = new ArrayList<UUID>();
    for (int i = 0; i < 5; i++) {
      circle.add(written(i % 2 == 0 ? friend : me, PUBLIC, 60));
      others.add(written(stranger, PUBLIC, 60));
    }
    // Thứ tự uuid của PostgreSQL là theo byte, như so chuỗi hex.
    Comparator<UUID> byBytes = Comparator.comparing(UUID::toString);
    circle.sort(byBytes.reversed());
    others.sort(byBytes.reversed());

    var pages = rest(me, null, 2);

    assertThat(ids(pages, "CIRCLE")).containsExactlyElementsOf(circle);
    assertThat(ids(pages, "PUBLIC")).containsExactlyElementsOf(others);
    assertThat(allOfAuthor(me, stranger.id(), 2)).containsExactlyElementsOf(others);
  }

  @Test
  void aLockedPersonsPostsFallOutAndAPageReadsAtMostFiveRounds() {
    var me = named("Tôi");
    var locked = named("Bị khoá");
    var stranger = named("Lạ");
    var run = new ArrayList<UUID>();
    for (int i = 0; i < 80; i++) {
      run.add(written(locked, PUBLIC, 10 + i));
    }
    var others = new ArrayList<UUID>();
    for (int i = 0; i < 15; i++) {
      others.add(written(stranger, PUBLIC, 100 + i));
    }
    USERS.lock(locked.id());

    var first = page(feed(me, null, 10));

    assertThat(first.section()).isEqualTo("PUBLIC");
    assertThat(first.ids()).isEmpty();
    // Năm vòng, mỗi vòng 10 bài: trang sau đọc tiếp từ sau bài thứ 50.
    assertThat(new String(Base64.getUrlDecoder().decode(first.next()), StandardCharsets.US_ASCII))
        .endsWith(run.get(49).toString());
    var second = page(feed(me, first.next(), 10));
    assertThat(second.ids()).containsExactlyElementsOf(others.subList(0, 10));
    var third = page(feed(me, second.next(), 10));
    assertThat(third.ids()).containsExactlyElementsOf(others.subList(10, 15));
    assertThat(third.next()).isNull();
  }

  @Test
  void aShortCirclePageOfAFriendLockedAfterTheCircleWasRememberedIsFilled() {
    var me = named("Tôi");
    var friend = named("Bạn");
    var locked = named("Sẽ bị khoá");
    USERS.befriend(me.id(), friend.id());
    USERS.befriend(me.id(), locked.id());
    var mine = new ArrayList<UUID>();
    for (int i = 0; i < 8; i++) {
      written(locked, FRIENDS, 10 + i * 2);
      mine.add(written(friend, FRIENDS, 11 + i * 2));
    }
    assertThat(page(feed(me, null, 20)).ids()).hasSize(16);
    USERS.lock(locked.id());
    redis.delete("community:user-summary:" + locked.id());

    var page = page(feed(me, null, 5));

    assertThat(page.ids()).containsExactlyElementsOf(mine.subList(0, 5));
  }

  @Test
  void aPersonWithNothingToSeeInTheCircleGoesStraightToEveryoneElse() {
    var me = named("Tôi");
    var stranger = named("Lạ");

    var nothing = page(feed(me, null, 10));
    assertThat(nothing).isEqualTo(new Page("PUBLIC", List.of(), null, true));

    var theirs = written(stranger, PUBLIC, 50);
    assertThat(page(feed(me, null, 10)))
        .isEqualTo(new Page("PUBLIC", List.of(theirs), null, true));

    // Có bài của mình: phần CIRCLE trước, rồi con trỏ dẫn sang PUBLIC.
    var mine = written(me, ONLY_ME, 90);
    var first = page(feed(me, null, 10));
    assertThat(first.section()).isEqualTo("CIRCLE");
    assertThat(first.ids()).containsExactly(mine);
    assertThat(first.emptyCircle()).isTrue();
    assertThat(page(feed(me, first.next(), 10)))
        .isEqualTo(new Page("PUBLIC", List.of(theirs), null, true));
  }

  @Test
  void friendsWhoWroteNothingDoNotCountAsAnEmptyCircle() {
    var me = named("Tôi");
    USERS.befriend(me.id(), named("Bạn").id());
    var theirs = written(named("Lạ"), PUBLIC, 50);

    assertThat(page(feed(me, null, 10)))
        .isEqualTo(new Page("PUBLIC", List.of(theirs), null, false));
  }

  @Test
  void aLastPageExactlyFullStillLeadsOn() {
    var me = named("Tôi");
    var mine = new ArrayList<UUID>();
    for (int i = 0; i < 20; i++) {
      mine.add(written(me, PUBLIC, 10 + i));
    }

    var pages = rest(me, null, 10);

    assertThat(ids(pages, "CIRCLE")).containsExactlyElementsOf(mine);
    assertThat(pages).extracting(Page::section).containsExactly("CIRCLE", "CIRCLE", "PUBLIC");
    // Cỡ mặc định là 10.
    assertThat(page(call("GET", FEED, me.token())).ids()).hasSize(10);
  }

  @Test
  void theNextPageFollowsTheRelationsOfNow() {
    var me = named("Tôi");
    var a = named("A");
    var b = named("B");
    USERS.befriend(me.id(), a.id());
    var friendsOnly = new ArrayList<UUID>();
    var mine = new ArrayList<UUID>();
    for (int i = 0; i < 20; i++) {
      friendsOnly.add(written(a, FRIENDS, 10 + i * 3));
      mine.add(written(me, PUBLIC, 11 + i * 3));
      written(b, PUBLIC, 12 + i * 3);
    }
    var first = page(feed(me, null, 6));
    USERS.unfriend(me.id(), a.id());
    USERS.follow(me.id(), b.id());
    forgetCircle(me);

    var later = rest(me, first.next(), 6);

    var shown = later.stream().flatMap(it -> it.ids().stream()).toList();
    assertThat(shown).doesNotContainAnyElementsOf(friendsOnly).doesNotHaveDuplicates();
    assertThat(first.ids()).doesNotContainAnyElementsOf(shown);
    assertThat(ids(later, "CIRCLE")).containsAll(mine.subList(3, 20));
  }

  @Test
  void aBrokenCursorOrSizeIsRefused() {
    var me = named("Tôi");
    var author = named("An");
    written(author, PUBLIC, 10);
    written(author, PUBLIC, 20);
    var feedCursor = page(feed(me, null, 1)).next();
    var authorCursor = page(ofAuthor(me, author.id(), null, 1)).next();

    for (var size : List.of("0", "21", "-1", "x", "1.5")) {
      for (var path : List.of(FEED + "?size=", POSTS + "?authorId=" + author.id() + "&size=")) {
        var response = call("GET", path + size, me.token());
        assertThat(response.statusCode()).as(path + size).isEqualTo(400);
        assertThat(code(response)).isEqualTo("VALIDATION_FAILED");
      }
    }
    var uuid = UUID.randomUUID().toString();
    for (var text :
        List.of(
            "", "abc", "%21%21", feedCursor + "=", base64("Q:1:" + uuid), base64("P:-1:" + uuid),
            base64("P:01:" + uuid), base64("P:1:0-0-0-0-0"), base64("C"), base64("P:1"),
            base64("P:999999999999999999:" + uuid), authorCursor)) {
      var response = call("GET", FEED + "?cursor=" + text, me.token());
      assertThat(response.statusCode()).as(text).isEqualTo(400);
      assertThat(code(response)).isEqualTo("VALIDATION_FAILED");
    }
    for (var text :
        List.of("", "abc", authorCursor + "=", base64("-1:" + uuid), base64("1"), feedCursor)) {
      var response =
          call("GET", POSTS + "?authorId=" + author.id() + "&cursor=" + text, me.token());
      assertThat(response.statusCode()).as(text).isEqualTo(400);
      assertThat(code(response)).isEqualTo("VALIDATION_FAILED");
    }
    assertThat(call("GET", POSTS, me.token()).statusCode()).isEqualTo(400);
    assertThat(call("GET", POSTS + "?authorId=x", me.token()).statusCode()).isEqualTo(400);
  }

  private static String base64(String text) {
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(text.getBytes(StandardCharsets.US_ASCII));
  }

  @Test
  void whenNamesOrRelationsCannotBeAskedNothingIsShown() {
    var me = named("Tôi");
    var author = named("An");
    written(author, PUBLIC, 10);
    USERS.summariesDown = true;

    for (var response : List.of(feed(me, null, 10), ofAuthor(me, author.id(), null, 10))) {
      assertThat(response.statusCode()).isEqualTo(503);
      assertThat(response.body()).doesNotContain("bài PUBLIC");
    }
    USERS.summariesDown = false;
    forgetCircle(me);
    USERS.circleStatus = 500;
    for (var response : List.of(feed(me, null, 10), ofAuthor(me, author.id(), null, 10))) {
      assertThat(response.statusCode()).isEqualTo(503);
    }
  }
}
