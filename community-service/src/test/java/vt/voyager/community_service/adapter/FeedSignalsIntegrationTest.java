package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static vt.voyager.community_service.domain.value.PostVisibility.PUBLIC;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** TC-016: tín hiệu gửi đi và công tắc cá nhân hoá; đối chiếu bằng thân yêu cầu service giả nhận. */
class FeedSignalsIntegrationTest extends FeedTestSupport {
  private static final int DAY = 86_400;
  private static int forgotten;

  Member me;
  Member friend;
  Member other;
  Member one;
  Member two;

  @BeforeEach
  void people() {
    me = named("Tôi");
    friend = named("Bạn");
    other = named("Bạn khác");
    one = named("Lạ một");
    two = named("Lạ hai");
    USERS.befriend(me.id(), friend.id());
    USERS.befriend(me.id(), other.id());
    // Người bị khoá của các test trước vẫn còn trong service giả.
    USERS.unlockAll();
    // Danh sách tài khoản bị khoá được nhớ 60 giây; mỗi lần đi xa hơn lần trước, cách nhau cả giờ
    // để không trùng với những bước đẩy giờ trong từng test.
    CLOCK.advance(Duration.ofHours(++forgotten));
  }

  private UUID tagged(Member author, int secondsAgo, String... tags) {
    var id = written(author, PUBLIC, secondsAgo);
    for (var tag : tags) {
      jdbc.update(
          "insert into post_hashtags (tag, post_id, created_at) values (?, ?, now())", tag, id);
    }
    return id;
  }

  private void reacted(UUID post, UUID target, Member who, int secondsAgo) {
    jdbc.update(
        "insert into reactions (target_id, user_id, post_id, kind, created_at)"
            + " values (?, ?, ?, 'LIKE', now() - ? * interval '1 second')",
        target,
        who.id(),
        post,
        secondsAgo);
  }

  private void reacted(UUID post, Member who, int secondsAgo) {
    reacted(post, post, who, secondsAgo);
  }

  private UUID commented(UUID post, Member who, int secondsAgo) {
    var id = UUID.randomUUID();
    jdbc.update(
        "insert into post_comments (id, post_id, author_id, client_comment_id, body, created_at)"
            + " values (?, ?, ?, gen_random_uuid(), 'x', now() - ? * interval '1 second')",
        id,
        post,
        who.id(),
        secondsAgo);
    return id;
  }

  private UUID shared(UUID original, Member who, int secondsAgo) {
    var id = written(who, PUBLIC, secondsAgo);
    jdbc.update("update posts set shared_post_id = ? where id = ?", original, id);
    return id;
  }

  private JsonNode sent(Member who) {
    RECOMMEND.calls.clear();
    page(feed(who, null, 5));
    var calls =
        RECOMMEND.calls.stream()
            .filter(it -> it.path().equals("/internal/recommendations/posts"))
            .toList();
    assertThat(calls).hasSize(1);
    assertThat(calls.getFirst().authorization()).isEqualTo("Bearer service-token");
    return calls.getFirst().body();
  }

  private static List<String> strings(JsonNode body, String name) {
    return body.path(name).valueStream().map(JsonNode::asString).toList();
  }

  private static List<String> text(UUID... ids) {
    return java.util.Arrays.stream(ids).map(UUID::toString).toList();
  }

  private static void assertNoSignal(JsonNode body) {
    for (var name :
        List.of("interests", "styles", "hashtags", "authors", "friendPosts", "excludedPostIds")) {
      assertThat(body.path(name).isArray()).as(name).isTrue();
      assertThat(body.path(name).size()).as(name).isZero();
    }
  }

  @Test
  void theSignalsAreMyLatestInteractionsAndMyFriends() {
    USERS.profile(me.id(), List.of("BEACH", "CAFE"), List.of("NATURE"), true);
    var older = tagged(one, 3_000, "bien", "cu");
    var newer = tagged(two, 3_000, "nui");
    var viaShare = tagged(one, 3_000, "cafe");
    var oldPost = tagged(two, 31 * DAY, "xua");
    reacted(older, me, 300);
    commented(newer, me, 100);
    shared(viaShare, me, 200);
    reacted(oldPost, me, 400);
    // Không tính: cảm xúc ở bình luận, bài của chính mình, tương tác đã bỏ.
    var untouched = tagged(two, 3_000, "khong");
    reacted(untouched, commented(untouched, one, 50), me, 40);
    reacted(tagged(me, 3_000, "minh"), me, 10);
    var removed = tagged(one, 3_000, "bo");
    reacted(removed, me, 10);
    jdbc.update("delete from reactions where post_id = ?", removed);
    // Bạn bè: hai người cùng tương tác thì đứng trước; cảm xúc ở bình luận, việc quá 30 ngày không tính.
    var both = tagged(one, 4_000);
    var single = tagged(two, 4_000);
    reacted(both, friend, 500);
    commented(both, other, 600);
    reacted(single, friend, 20);
    reacted(untouched, commented(untouched, two, 50), other, 30);
    reacted(tagged(one, 4_000), friend, 31 * DAY);
    // Người cần loại: người quen, người đang chặn nhau, tài khoản bị khoá.
    var followed = UUID.randomUUID();
    var blockedByMe = UUID.randomUUID();
    var blockingMe = UUID.randomUUID();
    var locked = UUID.randomUUID();
    USERS.follow(me.id(), followed);
    USERS.block(me.id(), blockedByMe);
    USERS.block(blockingMe, me.id());
    USERS.lock(locked);

    var body = sent(me);

    assertThat(body.propertyNames())
        .containsExactlyInAnyOrder(
            "interests", "styles", "hashtags", "authors", "friendPosts", "excludedAuthorIds",
            "excludedPostIds", "size");
    assertThat(strings(body, "interests")).containsExactly("BEACH", "CAFE");
    assertThat(strings(body, "styles")).containsExactly("NATURE");
    // Mới tương tác nhất trước: bình luận, chia sẻ, cảm xúc, rồi bài cũ.
    assertThat(strings(body, "hashtags").subList(0, 2)).containsExactly("nui", "cafe");
    assertThat(strings(body, "hashtags").subList(2, 4)).containsExactlyInAnyOrder("bien", "cu");
    assertThat(strings(body, "hashtags")).hasSize(5).endsWith("xua");
    assertThat(strings(body, "authors")).isEqualTo(text(two.id(), one.id()));
    assertThat(strings(body, "friendPosts")).isEqualTo(text(both, single));
    assertThat(strings(body, "excludedPostIds"))
        .containsExactlyInAnyOrderElementsOf(text(older, newer, viaShare));
    assertThat(strings(body, "excludedAuthorIds"))
        .containsExactlyInAnyOrderElementsOf(
            text(me.id(), friend.id(), other.id(), followed, blockedByMe, blockingMe, locked));
    assertThat(body.path("size").asInt()).isEqualTo(500);
  }

  @Test
  void atMostAHundredHashtagsAndAuthorsAndTwentyActionsOfAFriend() {
    for (int i = 0; i < 120; i++) {
      reacted(tagged(named("Người " + i), 3_000, "the" + i), me, 1_000 + i);
    }
    var theirs = new java.util.ArrayList<UUID>();
    for (int i = 0; i < 25; i++) {
      var post = tagged(one, 5_000);
      theirs.add(post);
      reacted(post, friend, 10 + i);
    }

    var body = sent(me);

    assertThat(strings(body, "hashtags")).hasSize(100).contains("the0").doesNotContain("the100");
    assertThat(strings(body, "authors")).hasSize(100);
    assertThat(strings(body, "friendPosts")).isEqualTo(
        theirs.subList(0, 20).stream().map(UUID::toString).toList());
  }

  @Test
  void switchedOffNothingPersonalIsSentAndTwoPeopleSendTheSame() {
    // Hai người cùng tắt, là bạn của nhau và chỉ của nhau nên loại cùng những người đăng.
    var a = named("A");
    var b = named("B");
    USERS.befriend(a.id(), b.id());
    USERS.profile(a.id(), List.of("BEACH"), List.of("NATURE"), false);
    USERS.profile(b.id(), List.of("HISTORY"), List.of(), false);
    var post = tagged(one, 3_000, "bien");
    reacted(post, a, 10);
    reacted(tagged(two, 3_000, "nui"), b, 10);

    var first = sent(a);

    assertNoSignal(first);
    assertThat(strings(first, "excludedAuthorIds"))
        .containsExactlyInAnyOrderElementsOf(text(a.id(), b.id()));
    assertThat(sent(b)).isEqualTo(first);
  }

  @Test
  void withoutTheProfileInASecondTheFeedIsAsSwitchedOff() {
    USERS.profile(me.id(), List.of("BEACH"), List.of(), true);
    var post = written(one, PUBLIC, 100);
    reacted(post, me, 10);
    page(feed(me, null, 5));

    USERS.profileDelayMillis = 3_000;
    long started = System.nanoTime();
    var slow = sent(me);
    var waited = since(started);
    System.out.println("ĐO sở thích treo: bảng tin trả sau " + waited.toMillis() + " ms");
    assertNoSignal(slow);
    assertThat(waited).isBetween(Duration.ofMillis(900), Duration.ofMillis(2_000));

    USERS.profileDelayMillis = 0;
    USERS.profileStatus = 503;
    // N23: trong 2 phút thì dùng lại thứ tự, không hỏi.
    CLOCK.advance(Duration.ofSeconds(121));
    assertNoSignal(sent(me));
    assertThat(page(feed(me, null, 5)).ids()).containsExactly(post);
  }

  @Test
  void withoutRecommendServiceTheRecommendedLineIsTheNewestPublicPosts() {
    var older = written(one, PUBLIC, 200);
    var newer = written(two, PUBLIC, 100);
    var theirs = written(friend, PUBLIC, 300);
    RECOMMEND.recommended.addAll(List.of(older, newer));
    assertThat(page(feed(me, null, 5)).ids()).containsExactly(theirs, older, newer);

    RECOMMEND.status = 503;
    // N23: quá 30 phút thì thứ tự đã giữ không còn dùng tạm được.
    CLOCK.advance(Duration.ofMinutes(31));
    var down = page(feed(me, null, 1));
    assertThat(down.ids()).containsExactly(theirs);
    assertThat(page(feed(me, down.next(), 5)).ids()).containsExactly(newer, older);

    RECOMMEND.status = 400;
    assertThat(page(feed(me, null, 5)).ids()).containsExactly(theirs, newer, older);

    RECOMMEND.status = 0;
    RECOMMEND.delayMillis = 3_000;
    long started = System.nanoTime();
    var slow = page(feed(me, null, 5));
    var waited = since(started);
    System.out.println("ĐO recommend-service treo: bảng tin trả sau " + waited.toMillis() + " ms");
    assertThat(slow.ids()).containsExactly(theirs, newer, older);
    assertThat(waited).isBetween(Duration.ofMillis(900), Duration.ofMillis(1_450));
  }

  @Test
  void moreThanTenThousandExcludedPeopleAreCutAndTheOnesThatComeThroughAreDropped() {
    for (int i = 0; i < 10_001; i++) {
      USERS.follow(me.id(), new UUID(-1, i));
    }
    // Sắp theo mã thì người này đứng sau cùng, nên bị cắt khỏi danh sách gửi đi.
    var last = new Member(new UUID(Long.MAX_VALUE, -1), null);
    USERS.follow(me.id(), last.id());
    USERS.name(last.id(), "Cuối");
    var theirs = written(last, PUBLIC, 100);
    var stranger = written(one, PUBLIC, 200);
    RECOMMEND.recommended.addAll(List.of(theirs, stranger));

    var body = sent(me);

    assertThat(body.path("excludedAuthorIds").size()).isEqualTo(10_000);
    assertThat(strings(body, "excludedAuthorIds")).doesNotContain(last.id().toString());
    assertThat(page(feed(me, null, 5)).ids()).containsExactly(theirs, stranger);
  }

  @Test
  void moreThanTenThousandInteractedPostsAreCutAndTheOnesThatComeThroughAreDropped() {
    jdbc.update(
        "insert into posts (id, author_id, client_post_id, body, visibility, created_at)"
            + " select gen_random_uuid(), ?, gen_random_uuid(), 'x', 'PUBLIC',"
            + " now() - interval '1 hour' - i * interval '1 millisecond'"
            + " from generate_series(1, 10050) i",
        one.id());
    jdbc.update(
        "insert into reactions (target_id, user_id, post_id, kind, created_at)"
            + " select id, ?, id, 'LIKE', now() from posts where author_id = ?",
        me.id(),
        one.id());
    var fresh = written(two, PUBLIC, 100);
    var all = jdbc.queryForList("select id from posts where author_id = ?", UUID.class, one.id());
    var sent = new java.util.HashSet<>(strings(sent(me), "excludedPostIds"));
    assertThat(sent).hasSize(10_000);
    // Những bài không nằm trong danh sách gửi đi vẫn không được vào nửa đề xuất đã chụp.
    var through = all.stream().filter(it -> !sent.contains(it.toString())).toList();
    assertThat(through).hasSize(50);
    RECOMMEND.recommended.addAll(through);
    RECOMMEND.recommended.add(fresh);
    // N23: phải quá 2 phút mới tính lại.
    CLOCK.advance(Duration.ofSeconds(121));

    var first = page(feed(me, null, 3));

    assertThat(first.ids().getFirst()).isEqualTo(fresh);
  }
}
