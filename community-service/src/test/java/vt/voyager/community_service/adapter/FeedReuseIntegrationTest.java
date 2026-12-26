package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static vt.voyager.community_service.domain.value.PostVisibility.PUBLIC;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vt.voyager.community_service.application.dto.FeedProfile;
import vt.voyager.community_service.application.dto.RankedPosts;
import vt.voyager.community_service.application.dto.RecommendationQuery;
import vt.voyager.community_service.application.port.outbound.RankedPostsStorePort;
import vt.voyager.community_service.application.port.outbound.SearchIndexPort;
import vt.voyager.community_service.domain.exception.SearchUnavailableException;
import vt.voyager.community_service.domain.value.Circle;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/** TC-027: dùng lại thứ tự đề xuất (ADR-011) qua API thật. */
class FeedReuseIntegrationTest extends FeedTestSupport {
  Member me;
  Member one;
  Member two;
  Member three;
  UUID a;
  UUID b;
  UUID c;

  @BeforeEach
  void people() {
    me = named("Tôi");
    one = named("Lạ một");
    two = named("Lạ hai");
    three = named("Lạ ba");
    a = written(one, PUBLIC, 100);
    b = written(two, PUBLIC, 200);
    c = written(three, PUBLIC, 300);
  }

  /** Thứ tự khác "mới nhất trước" để phân biệt được. */
  private void answers(UUID... ids) {
    RECOMMEND.recommended.clear();
    RECOMMEND.recommended.addAll(List.of(ids));
  }

  private List<UUID> open() {
    return page(feed(me, null, 10)).ids();
  }

  private long rankings() {
    synchronized (RECOMMEND.calls) {
      return RECOMMEND.calls.stream()
          .filter(it -> it.path().equals("/internal/recommendations/posts"))
          .count();
    }
  }

  @Autowired SearchIndexPort index;
  @Autowired RankedPostsStorePort store;

  private byte[] kept() {
    return redis.execute(
        (org.springframework.data.redis.core.RedisCallback<byte[]>)
            it -> it.stringCommands().get(("community:feed:ranked:" + me.id()).getBytes()));
  }

  @Test
  void theOrderIsReusedForTwoMinutesAndRefreshedInTheBackground() {
    answers(c, a, b);
    assertThat(open()).containsExactly(c, a, b);
    answers(b, c, a);

    CLOCK.advance(Duration.ofSeconds(20));
    assertThat(open()).containsExactly(c, a, b);
    assertThat(rankings()).isEqualTo(1);
    assertThat(redis.getExpire("community:feed:ranked:" + me.id())).isBetween(1_790L, 1_800L);

    CLOCK.advance(Duration.ofSeconds(20));
    var before = kept();
    assertThat(open()).containsExactly(c, a, b);
    await(() -> !java.util.Arrays.equals(kept(), before));
    assertThat(open()).containsExactly(b, c, a);
    assertThat(rankings()).isEqualTo(2);

    answers(a, b, c);
    CLOCK.advance(Duration.ofSeconds(121));
    assertThat(open()).containsExactly(a, b, c);
    assertThat(rankings()).isEqualTo(3);
  }

  @Test
  void changedInterestsAndSwitchingOffCountAtTheNextOpening() {
    USERS.profile(me.id(), List.of("BEACH"), List.of(), true);
    answers(c, a, b);
    open();
    answers(b, c, a);

    USERS.profile(me.id(), List.of("CAFE"), List.of(), true);
    assertThat(open()).containsExactly(b, c, a);
    answers(a, c, b);
    USERS.profile(me.id(), List.of("CAFE"), List.of(), false);
    assertThat(open()).containsExactly(a, c, b);
    assertThat(rankings()).isEqualTo(3);
  }

  @Test
  void followedBlockedAndInteractedSinceTheRankingLeaveTheRecommendedLine() {
    var d = written(named("Lạ bốn"), PUBLIC, 400);
    answers(d, c, b, a);
    assertThat(open()).containsExactly(d, c, b, a);

    USERS.follow(me.id(), one.id());
    USERS.block(me.id(), two.id());
    redis.delete("community:circle:" + me.id());
    jdbc.update(
        "insert into reactions (target_id, user_id, post_id, kind, created_at)"
            + " values (?, ?, ?, 'LIKE', now())",
        c,
        me.id(),
        c);

    var page = page(feed(me, null, 10));

    // a sang dòng người quen; b mất; c đã tương tác nên rời danh sách, về phần nối.
    assertThat(page.ids()).containsExactly(a, d, c);
    assertThat(page.followable()).containsExactly(false, true, true);
    assertThat(rankings()).isEqualTo(1);
  }

  @Test
  void whenRankingFailsTheOldOrderServesForThirtyMinutes() {
    answers(c, a, b);
    open();
    var before = kept();
    RECOMMEND.status = 503;

    // Việc nền hỏng: danh sách đang giữ còn nguyên.
    CLOCK.advance(Duration.ofSeconds(31));
    assertThat(open()).containsExactly(c, a, b);
    await(() -> rankings() == 2);
    pause(200);
    assertThat(kept()).isEqualTo(before);

    CLOCK.advance(Duration.ofMinutes(10));
    assertThat(open()).containsExactly(c, a, b);
    CLOCK.advance(Duration.ofMinutes(20));
    assertThat(open()).containsExactly(a, b, c);
    assertThat(kept()).isEqualTo(before);
  }

  @Test
  void aRealEmptyAnswerIsKept() {
    assertThat(open()).containsExactly(a, b, c);
    answers(c, a, b);

    assertThat(open()).containsExactly(a, b, c);
    assertThat(rankings()).isEqualTo(1);
  }

  @Test
  void twentyOpeningsAtOnceAskForOneRankingAndTheNewestOrderStays() throws Exception {
    answers(c, a, b);
    open();
    answers(b, c, a);
    CLOCK.advance(Duration.ofSeconds(31));
    var before = kept();
    RECOMMEND.rankingDelayMillis = 700;

    var tasks = new ArrayList<Callable<HttpResponse<String>>>();
    for (int i = 0; i < 20; i++) {
      tasks.add(() -> feed(me, null, 10));
    }
    for (var response : together(tasks)) {
      assertThat(response.statusCode()).isEqualTo(200);
    }
    await(() -> !java.util.Arrays.equals(kept(), before));
    pause(1_000);

    assertThat(rankings()).isEqualTo(2);
    assertThat(open()).containsExactly(b, c, a);
  }

  @Test
  void anOlderRankingNeverReplacesTheStoredOne() throws Exception {
    var user = new UserId(me.id());
    var now = CLOCK.instant().truncatedTo(ChronoUnit.MICROS);
    var mark = RankedPosts.markOf(FeedProfile.OFF);
    var newer = new RankedPosts(List.of(a, b), now, mark);
    store.save(user, newer);
    store.save(user, new RankedPosts(List.of(c), now.minusSeconds(1), mark));
    assertThat(store.find(user)).contains(newer);

    // Nhiều lần tính xong cùng một lúc: bản tính sau cùng ở lại.
    var tasks = new ArrayList<Callable<Boolean>>();
    for (int i = 0; i < 20; i++) {
      var ranked = new RankedPosts(List.of(i % 2 == 0 ? a : b), now.plusMillis(i), mark);
      tasks.add(
          () -> {
            store.save(user, ranked);
            return true;
          });
    }
    together(tasks);
    assertThat(store.find(user).orElseThrow().rankedAt()).isEqualTo(now.plusMillis(19));
  }

  /** TC-028: xếp hạng treo và chiếm hết chỗ. */
  @Test
  void hangingRankingsTakeOnlyTheirOwnPlaces() throws Exception {
    answers(c, a, b);
    open();
    CLOCK.advance(Duration.ofSeconds(31));
    RECOMMEND.calls.clear();
    RECOMMEND.rankingDelayMillis = 3_000;
    var query =
        new RecommendationQuery(
            List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), 10);
    var viewer =
        new Viewer(new UserId(me.id()), new Circle(Set.of(), Set.of(), Set.of()), false);

    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      for (int i = 0; i < 12; i++) {
        pool.submit(() -> index.recommendations(query));
      }
      await(() -> rankings() == 12);

      // Việc nền không đứng chờ chỗ.
      long started = System.nanoTime();
      assertThatThrownBy(() -> index.recommendationsIfFree(query))
          .isInstanceOf(SearchUnavailableException.class);
      assertThat(since(started)).isLessThan(Duration.ofMillis(200));

      started = System.nanoTime();
      assertThat(index.posts(List.of("bien"), viewer, null, 10)).isEmpty();
      assertThat(index.hashtags("b", Set.of(), 5)).isEmpty();
      assertThat(index.trending(Set.of(), 1, 5)).isEmpty();
      assertThat(open()).containsExactly(c, a, b);
      assertThat(since(started)).isLessThan(Duration.ofMillis(500));
      assertThat(rankings()).isEqualTo(12);
    }
  }
}
