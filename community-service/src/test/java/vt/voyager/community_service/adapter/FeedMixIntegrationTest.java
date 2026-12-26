package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static vt.voyager.community_service.domain.value.PostVisibility.FRIENDS;
import static vt.voyager.community_service.domain.value.PostVisibility.ONLY_ME;
import static vt.voyager.community_service.domain.value.PostVisibility.PUBLIC;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** TC-015: bảng tin trộn và giữ thứ tự. Danh sách đầy đủ tính bằng SQL riêng viết ở đây. */
class FeedMixIntegrationTest extends FeedTestSupport {
  private static final int DAY = 86_400;

  Member me;
  Member friend;
  Member followed;
  Member one;
  Member two;
  Member three;

  @BeforeEach
  void people() {
    me = named("Tôi");
    friend = named("Bạn");
    followed = named("Theo dõi");
    one = named("Lạ một");
    two = named("Lạ hai");
    three = named("Lạ ba");
    USERS.befriend(me.id(), friend.id());
    USERS.follow(me.id(), followed.id());
  }

  private void reacted(UUID post, UUID target, Member who) {
    jdbc.update(
        "insert into reactions (target_id, user_id, post_id, kind, created_at)"
            + " values (?, ?, ?, 'LIKE', now())",
        target,
        who.id(),
        post);
  }

  private UUID commented(UUID post, Member who) {
    var id = UUID.randomUUID();
    jdbc.update(
        "insert into post_comments (id, post_id, author_id, client_comment_id, body, created_at)"
            + " values (?, ?, ?, gen_random_uuid(), 'x', now())",
        id,
        post,
        who.id());
    return id;
  }

  private UUID shared(UUID original, Member who, int secondsAgo) {
    var id = written(who, PUBLIC, secondsAgo);
    jdbc.update("update posts set shared_post_id = ? where id = ?", original, id);
    return id;
  }

  private UUID unpublished(Member author, int secondsAgo) {
    var id = written(author, PUBLIC, secondsAgo);
    jdbc.update("update posts set published = false where id = ?", id);
    return id;
  }

  /** Bài của cả hai dòng; {@code listed} là câu trả lời của recommend-service. */
  private record Data(List<UUID> mine, List<UUID> theirs, List<UUID> strangers) {}

  private Data data() {
    var mine = new ArrayList<UUID>();
    var theirs = new ArrayList<UUID>();
    var strangers = new ArrayList<UUID>();
    for (int i = 0; i < 6; i++) {
      mine.add(written(me, i % 2 == 0 ? ONLY_ME : PUBLIC, 100 + i * 70));
      theirs.add(written(friend, i % 2 == 0 ? FRIENDS : PUBLIC, 110 + i * 60));
      theirs.add(written(followed, PUBLIC, 120 + i * 50));
      strangers.add(written(one, PUBLIC, 130 + i * 40));
      strangers.add(written(two, PUBLIC, 140 + i * 30));
      strangers.add(written(three, PUBLIC, 150 + i * 20));
    }
    // Cũ hơn 30 ngày: nhóm cuối của dòng người quen.
    theirs.add(written(friend, FRIENDS, 31 * DAY));
    theirs.add(written(followed, PUBLIC, 40 * DAY));
    mine.add(written(me, PUBLIC, 50 * DAY));
    strangers.add(written(one, PUBLIC, 33 * DAY));
    // Đã tương tác: cảm xúc, bình luận, chia sẻ.
    reacted(theirs.get(0), theirs.get(0), me);
    commented(theirs.get(1), me);
    shared(theirs.get(2), me, 5_000);
    mine.add(jdbc.queryForObject("select id from posts where shared_post_id = ?", UUID.class,
        theirs.get(2)));
    reacted(theirs.get(theirs.size() - 1), theirs.get(theirs.size() - 1), me);
    reacted(strangers.get(0), strangers.get(0), me);
    // Cảm xúc ở bình luận không tính; bài của mình không bao giờ tính.
    reacted(theirs.get(3), commented(theirs.get(3), friend), me);
    reacted(mine.get(0), mine.get(0), me);
    // Không ai trong số này được hiện.
    written(followed, FRIENDS, 13);
    written(friend, ONLY_ME, 17);
    written(friend, PUBLIC, 19, true);
    written(one, FRIENDS, 21);
    written(one, ONLY_ME, 22);
    written(two, PUBLIC, 23, true);
    unpublished(friend, 24);
    unpublished(one, 25);
    return new Data(mine, theirs, strangers);
  }

  /** Thứ tự recommend-service trả: có cả những mã community-service phải bỏ. */
  private void recommend(Data data) {
    var all = data.strangers();
    RECOMMEND.recommended.addAll(
        List.of(
            all.get(11),
            all.get(1),
            data.theirs().get(4),
            written(one, ONLY_ME, 30),
            UUID.randomUUID(),
            all.get(0),
            all.get(14),
            all.get(5),
            all.get(17),
            all.get(2)));
  }

  private static UUID[] array(Member... members) {
    var ids = new UUID[members.length];
    for (int i = 0; i < members.length; i++) {
      ids[i] = members[i].id();
    }
    return ids;
  }

  private static final String INTERACTED =
      "(p.author_id <> ? and (exists (select 1 from reactions r where r.target_id = p.id"
          + " and r.user_id = ?) or exists (select 1 from post_comments c where c.post_id = p.id"
          + " and c.author_id = ?) or exists (select 1 from posts s where s.shared_post_id = p.id"
          + " and s.author_id = ?)))";

  private static final String SEEN =
      "(p.author_id = ? or (p.published and not p.broken and p.author_id <> all(?)"
          + " and (p.visibility = 'PUBLIC' or (p.visibility = 'FRIENDS'"
          + " and p.author_id = any(?)))))";

  /** Dòng người quen theo N2: ba nhóm, hoặc một nhóm khi tắt cá nhân hoá. */
  private List<UUID> acquaintanceLine(
      UUID[] acquaintances, UUID[] friends, UUID[] blocked, boolean personalized) {
    var group =
        "case when not ? then 0 when p.created_at <= ? then 2 when "
            + INTERACTED
            + " then 1 else 0 end";
    return jdbc.queryForList(
        "select p.id from posts p where p.author_id = any(?) and "
            + SEEN
            + " order by "
            + group
            + ", p.created_at desc, p.id desc",
        UUID.class,
        acquaintances,
        me.id(),
        blocked,
        friends,
        personalized,
        start.minus(Duration.ofDays(30)).atOffset(ZoneOffset.UTC),
        me.id(),
        me.id(),
        me.id(),
        me.id());
  }

  /** Dòng đề xuất theo N4: danh sách đã chụp (bỏ bài đã tương tác), rồi mọi bài còn lại. */
  private List<UUID> recommendedLine(
      UUID[] acquaintances,
      UUID[] friends,
      UUID[] blocked,
      List<UUID> listed,
      boolean personalized) {
    var visible =
        jdbc.queryForList(
            "select p.id from posts p where p.author_id <> all(?) and "
                + SEEN
                + " order by p.created_at desc, p.id desc",
            UUID.class,
            acquaintances,
            me.id(),
            blocked,
            friends);
    var interacted =
        jdbc.queryForList(
            "select p.id from posts p where p.created_at > ? and " + INTERACTED,
            UUID.class,
            start.minus(Duration.ofDays(30)).atOffset(ZoneOffset.UTC),
            me.id(),
            me.id(),
            me.id(),
            me.id());
    var line = new ArrayList<UUID>();
    listed.stream()
        .filter(visible::contains)
        .filter(it -> !personalized || !interacted.contains(it))
        .forEach(line::add);
    // Phần nối có cả bài đã tương tác bị bỏ khỏi danh sách (N4).
    visible.stream().filter(it -> !line.contains(it)).toList().forEach(line::add);
    return line;
  }

  private void assertFollowable(List<Page> pages, Set<UUID> acquaintances) {
    for (var page : pages) {
      for (int i = 0; i < page.ids().size(); i++) {
        var author =
            jdbc.queryForObject(
                "select author_id from posts where id = ?", UUID.class, page.ids().get(i));
        assertThat(page.followable().get(i)).isEqualTo(!acquaintances.contains(author));
      }
    }
  }

  @Test
  void scrollingToTheEndShowsEveryVisiblePostOnceInTurns() {
    var data = data();
    recommend(data);
    var acquaintances = array(me, friend, followed);
    var expected =
        mixed(
            acquaintanceLine(acquaintances, array(friend), new UUID[0], true),
            recommendedLine(
                acquaintances, array(friend), new UUID[0], RECOMMEND.recommended, true));

    for (int size : new int[] {1, 3, 7, 20}) {
      var pages = rest(me, null, size);

      assertThat(ids(pages)).as("cỡ " + size).containsExactlyElementsOf(expected);
      assertThat(pages).allMatch(it -> it.ids().size() <= size && !it.emptyCircle());
      assertFollowable(pages, Set.of(me.id(), friend.id(), followed.id()));
    }
    var answer = body(feed(me, null, 1)).path("items").get(0);
    assertThat(answer.propertyNames()).containsExactlyInAnyOrder("post", "followable");
  }

  @Test
  void theOrderOfTheOpeningStaysWhileThingsChangeBetweenPages() {
    var data = data();
    recommend(data);
    var acquaintances = array(me, friend, followed);
    var mineBefore = acquaintanceLine(acquaintances, array(friend), new UUID[0], true);
    var othersBefore =
        recommendedLine(acquaintances, array(friend), new UUID[0], RECOMMEND.recommended, true);
    var friendsOnly = written(two, FRIENDS, 145);
    var first = page(feed(me, null, 4));

    var deleted = List.of(data.theirs().get(10), data.strangers().get(2));
    var narrowed = data.theirs().get(11);
    assertThat(first.ids()).doesNotContainAnyElementsOf(deleted).doesNotContain(narrowed);
    deleted.forEach(it -> jdbc.update("delete from posts where id = ?", it));
    jdbc.update("update posts set visibility = 'ONLY_ME' where id = ?", narrowed);
    // Tương tác giữa chừng không đổi nhóm; bài mới không vào trang sau.
    reacted(data.theirs().get(8), data.theirs().get(8), me);
    written(friend, PUBLIC, -30);
    written(one, PUBLIC, -30);
    USERS.unfollow(me.id(), followed.id());
    USERS.follow(me.id(), one.id());
    USERS.befriend(me.id(), two.id());
    USERS.block(me.id(), three.id());
    redis.delete("community:circle:" + me.id());

    var later = rest(me, first.next(), 4);

    var blocked =
        jdbc.queryForList("select id from posts where author_id = ?", UUID.class, three.id());
    var mineNow = new ArrayList<>(mineBefore);
    mineNow.removeAll(deleted);
    mineNow.remove(narrowed);
    var othersNow = new ArrayList<>(othersBefore);
    othersNow.removeAll(deleted);
    var shown = new ArrayList<>(first.ids());
    shown.addAll(ids(later));
    // Ai thuộc dòng nào theo lúc mở: người theo dõi đã bỏ vẫn ở dòng người quen, người mới theo dõi
    // và bạn mới vẫn ở dòng đề xuất.
    assertThat(shown).doesNotHaveDuplicates();
    assertThat(shown.stream().filter(mineNow::contains).toList())
        .containsExactlyElementsOf(mineNow);
    // Bài Bạn bè của bạn mới nay xem được, nằm ở phần nối của dòng đề xuất.
    assertThat(shown).contains(friendsOnly);
    var expected = new ArrayList<>(othersNow);
    expected.removeIf(it -> blocked.contains(it) && !first.ids().contains(it));
    assertThat(shown.stream().filter(it -> !mineNow.contains(it) && !it.equals(friendsOnly)).toList())
        .containsExactlyElementsOf(expected);
    assertFollowable(later, Set.of(me.id(), friend.id(), one.id(), two.id()));
  }

  @Test
  void theSameCursorGivesTheSamePage() {
    var data = data();
    recommend(data);
    var first = page(feed(me, null, 5));
    var second = page(feed(me, first.next(), 5));

    assertThat(page(feed(me, first.next(), 5))).isEqualTo(second);
    assertThat(second.ids()).doesNotContainAnyElementsOf(first.ids());
  }

  @Test
  void switchedOffTheAcquaintanceLineIsNewestFirstAndInteractedPostsStayListed() {
    USERS.profile(me.id(), List.of("BEACH"), List.of(), false);
    var data = data();
    recommend(data);
    var acquaintances = array(me, friend, followed);

    var pages = rest(me, null, 6);

    assertThat(ids(pages))
        .containsExactlyElementsOf(
            mixed(
                acquaintanceLine(acquaintances, array(friend), new UUID[0], false),
                recommendedLine(
                    acquaintances, array(friend), new UUID[0], RECOMMEND.recommended, false)));
  }

  @Test
  void manyAcquaintancesWithNoPostsGiveTheSameAnswer() {
    for (int i = 0; i < 300; i++) {
      USERS.follow(me.id(), UUID.randomUUID());
    }
    var data = data();
    var acquaintances =
        jdbc.queryForList("select distinct author_id from posts", UUID.class).stream()
            .filter(it -> Set.of(me.id(), friend.id(), followed.id()).contains(it))
            .toArray(UUID[]::new);

    var pages = rest(me, null, 4);

    assertThat(ids(pages))
        .containsExactlyElementsOf(
            mixed(
                acquaintanceLine(acquaintances, array(friend), new UUID[0], true),
                recommendedLine(acquaintances, array(friend), new UUID[0], List.of(), true)));
    assertThat(data.mine()).isNotEmpty();
  }

  @Test
  void myWaitingPostIsInMyOwnNewOpeningAndInNobodyElses() {
    indexAnswers = false;
    var older = written(me, PUBLIC, 100);
    var created = publish(me, "đang chờ vào chỉ mục");
    assertThat(created.statusCode()).isEqualTo(201);
    var waiting = UUID.fromString(body(created).path("id").asString());

    var item = body(feed(me, null, 10)).path("items").get(0);
    assertThat(item.path("post").path("publishing").path("state").asString())
        .isEqualTo("PUBLISHING");
    assertThat(page(feed(me, null, 10)).ids()).containsExactly(waiting, older);
    assertThat(page(feed(friend, null, 10)).ids()).doesNotContain(waiting);
    assertThat(page(feed(one, null, 10)).ids()).doesNotContain(waiting);
  }

  private void assertExpired(HttpResponse<String> response) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(410);
    assertThat(code(response)).isEqualTo("FEED_EXPIRED");
  }

  private Set<String> openings(Member person) {
    return redis.keys("community:feed:opening:" + person.id() + ":*");
  }

  @Test
  void theSixthOpeningDropsTheOldestAndAnotherPersonsCursorIsExpired() {
    written(me, PUBLIC, 10);
    written(me, PUBLIC, 20);
    var cursors = new ArrayList<String>();
    for (int i = 0; i < 5; i++) {
      cursors.add(page(feed(me, null, 1)).next());
    }
    // Đọc Opening cũ nhất không đổi việc nó là cái cũ nhất.
    page(feed(me, cursors.getFirst(), 1));
    cursors.add(page(feed(me, null, 1)).next());

    assertExpired(feed(me, cursors.getFirst(), 1));
    for (var cursor : cursors.subList(1, 6)) {
      assertThat(feed(me, cursor, 1).statusCode()).isEqualTo(200);
    }
    assertExpired(feed(friend, cursors.getLast(), 1));
    assertThat(openings(me)).hasSize(5);
  }

  @Test
  void anOpeningLivesThirtyMinutesFromItsLastRead() throws Exception {
    written(me, PUBLIC, 10);
    written(me, PUBLIC, 20);
    var cursor = page(feed(me, null, 1)).next();
    var key = openings(me).iterator().next();
    assertThat(redis.getExpire(key)).isBetween(1_790L, 1_800L);

    redis.expire(key, Duration.ofSeconds(100));
    page(feed(me, cursor, 1));
    assertThat(redis.getExpire(key)).isBetween(1_790L, 1_800L);
    assertThat(redis.getExpire("community:feed:openings:" + me.id())).isGreaterThan(1_790L);

    redis.expire(key, Duration.ofMillis(1));
    TimeUnit.MILLISECONDS.sleep(20);
    assertExpired(feed(me, cursor, 1));
  }

  @Test
  void openingsThatExpiredDoNotPushOutOneThatIsStillRead() {
    written(me, PUBLIC, 10);
    written(me, PUBLIC, 20);
    var kept = page(feed(me, null, 1)).next();
    var keptKey = openings(me).iterator().next();
    for (int i = 0; i < 4; i++) {
      page(feed(me, null, 1));
    }
    openings(me).stream().filter(it -> !it.equals(keptKey)).forEach(redis::delete);

    page(feed(me, null, 1));

    assertThat(feed(me, kept, 1).statusCode()).isEqualTo(200);
  }

  @Test
  void twentyOpeningsAtOnceLeaveFive() throws Exception {
    written(me, PUBLIC, 10);
    written(me, PUBLIC, 20);
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      var sent =
          new ArrayList<java.util.concurrent.Future<HttpResponse<String>>>();
      for (int i = 0; i < 20; i++) {
        sent.add(pool.submit(() -> feed(me, null, 1)));
      }
      for (var response : sent) {
        assertThat(response.get().statusCode()).isEqualTo(200);
      }
    }

    assertThat(openings(me)).hasSize(5);
    assertThat(redis.opsForZSet().size("community:feed:openings:" + me.id())).isEqualTo(5);
  }

  @Test
  void anOldOrDamagedCursorIsRefused() {
    for (var text :
        List.of("C", "P", "F|-|0|-|0|-", "F|-|3|-|0|-|A", "F|x|0|-|0|-|A", "F|-|0|-|501|-|A",
            "F|-|00|-|0|-|A", "F|-|0|1:2|0|-|A")) {
      var cursor =
          java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes());
      var response = feed(me, cursor, 1);
      assertThat(response.statusCode()).as(text).isEqualTo(400);
      assertThat(code(response)).isEqualTo("VALIDATION_FAILED");
    }
  }
}
