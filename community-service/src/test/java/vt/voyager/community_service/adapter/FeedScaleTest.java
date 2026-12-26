package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import vt.voyager.community_service.application.port.outbound.FeedSignalsPort;
import vt.voyager.community_service.domain.value.UserId;

/** TC-008 trên 200.000 bài; phần đo giờ chỉ chạy với {@code -Dtiming=true} (ba phút). */
class FeedScaleTest extends FeedTestSupport {

  @Autowired FeedSignalsPort signals;

  private record Person(String name, Member member, List<UUID> friends, List<UUID> followed) {}

  @BeforeEach
  void twoHundredThousandPosts() {
    FeedData.load(jdbc, start);
    for (int n = 1; n <= 10_000; n++) {
      USERS.name(FeedData.author(n), "Người " + n);
    }
  }

  @AfterEach
  void empty() {
    for (var table : List.of("posts", "reactions", "post_comments", "post_hashtags")) {
      jdbc.update("delete from " + table);
    }
  }

  private Person person(String name, List<UUID> friends, List<UUID> followed) {
    var me = named(name);
    friends.forEach(it -> USERS.befriend(me.id(), it));
    followed.forEach(it -> USERS.follow(me.id(), it));
    return new Person(name, me, friends, followed);
  }

  private List<Person> people() {
    return List.of(
        person("500 bạn, theo dõi 1.000", FeedData.authors(1, 500), FeedData.authors(501, 1500)),
        person(
            "1.500 người quen lâu không đăng",
            FeedData.authors(8501, 9000),
            FeedData.authors(9001, 10_000)),
        person("3 bạn", FeedData.authors(1, 3), List.of()));
  }

  /** Kết quả đúng, viết bằng SQL riêng, không dùng điều kiện của service. */
  private List<UUID> expected(Person person, boolean circle, int limit) {
    var friends = person.friends().toArray(UUID[]::new);
    var followed = person.followed().toArray(UUID[]::new);
    var condition =
        circle
            ? "(author_id = any(?) and visibility in ('PUBLIC', 'FRIENDS'))"
                + " or (author_id = any(?) and visibility = 'PUBLIC')"
            : "visibility = 'PUBLIC' and author_id <> all(?) and author_id <> all(?)";
    return jdbc.queryForList(
        "select id from posts where "
            + condition
            + " order by created_at desc, id desc limit "
            + limit,
        UUID.class,
        friends,
        followed);
  }

  @Test
  void everyKindOfPersonGetsExactlyTheirPostsInOrder() {
    for (var person : people()) {
      var acquaintance = expected(person, true, 300);
      var others = expected(person, false, 300);
      var shown = new ArrayList<UUID>();
      String cursor = null;
      do {
        var page = page(feed(person.member(), cursor, 20));
        shown.addAll(page.ids());
        cursor = page.next();
      } while (shown.size() < 200);

      assertThat(shown)
          .as(person.name())
          .containsExactlyElementsOf(mixed(acquaintance, others).subList(0, shown.size()));
    }
  }

  /**
   * NFR-003: mở bảng tin và trang kế của người 500 bạn, 1.500 người quen, trên 200.000 bài có 1 triệu
   * cảm xúc, 400.000 bình luận, 10.000 bài chia sẻ. Ngưỡng: gom tín hiệu 200 ms, cả lần mở 500 ms.
   */
  @Test
  @EnabledIfSystemProperty(named = "timing", matches = "true")
  void openingAndNextPageWithFiveHundredFriends() {
    var friends = FeedData.authors(1, 500);
    var person = person("500 bạn, theo dõi 1.000", friends, FeedData.authors(501, 1500));
    var me = person.member().id();
    var someone = "md5('a' || (1 + floor(random() * 10000)::int))::uuid";
    jdbc.update(
        "insert into reactions (target_id, user_id, post_id, kind, created_at)"
            + " select p.id, " + someone + ", p.id, 'LIKE',"
            + " p.created_at + random() * (now() - p.created_at)"
            + " from posts p, generate_series(1, 5) g on conflict do nothing");
    jdbc.update(
        "insert into post_comments (id, post_id, author_id, client_comment_id, body, created_at)"
            + " select gen_random_uuid(), p.id, " + someone + ", gen_random_uuid(), 'x',"
            + " p.created_at + random() * (now() - p.created_at)"
            + " from posts p, generate_series(1, 2) g");
    jdbc.update(
        "update posts set shared_post_id = md5('p' || (1 + floor(random() * 200000)::int))::uuid"
            + " where random() < 0.05");
    jdbc.update(
        "insert into reactions (target_id, user_id, post_id, kind, created_at)"
            + " select id, ?, id, 'LIKE', now() - random() * interval '20 days' from posts"
            + " order by random() limit 1000",
        me);
    jdbc.update(
        "insert into post_hashtags (tag, post_id, created_at) select 'the' || (abs(hashtext(id::text))"
            + " % 500), id, created_at from posts");
    for (var table : List.of("posts", "reactions", "post_comments", "post_hashtags")) {
      jdbc.execute("vacuum analyze " + table);
    }
    RECOMMEND.recommended.addAll(
        jdbc.queryForList(
            "select id from posts where visibility = 'PUBLIC' and author_id <> all(?)"
                + " order by random() limit 500",
            UUID.class,
            (Object) FeedData.authors(1, 1500).toArray(UUID[]::new)));

    var user = new UserId(me);
    var circle = friends.stream().map(UserId::new).collect(Collectors.toSet());
    var since = Instant.now().minus(Duration.ofDays(30));
    measure("gom tín hiệu (ba câu)", () -> {
      signals.mine(user);
      signals.seen(user, since);
      signals.friendPosts(circle, since);
    });
    measure("câu mine", () -> signals.mine(user));
    measure("câu seen", () -> signals.seen(user, since));
    measure("câu friends", () -> signals.friendPosts(circle, since));
    var next = new AtomicReference<String>();
    measure(
        "mở bảng tin, tính lại (service giả)",
        () -> {
          redis.delete("community:feed:ranked:" + me);
          next.set(page(feed(person.member(), null, 10)).next());
        });
    measure(
        "mở bảng tin, dùng lại thứ tự",
        () -> next.set(page(feed(person.member(), null, 10)).next()));
    measure("trang kế", () -> assertThat(page(feed(person.member(), next.get(), 10)).ids()).hasSize(10));
  }

  private static void measure(String name, Runnable work) {
    var times = new ArrayList<Long>();
    for (int i = 0; i < 30; i++) {
      long started = System.nanoTime();
      work.run();
      times.add(since(started).toNanos() / 1000);
    }
    long first = times.getFirst();
    Collections.sort(times);
    System.out.printf(
        "ĐO %s: lần đầu %.1f ms, trung vị %.1f ms, max %.1f ms%n",
        name, first / 1000.0, times.get(15) / 1000.0, times.getLast() / 1000.0);
  }

  /** 10 trang một giây trong 60 giây cho mỗi kiểu người; ngưỡng của story: 300 ms. */
  @Test
  @EnabledIfSystemProperty(named = "timing", matches = "true")
  void tenPagesASecondForAMinute() throws Exception {
    var slow = new ArrayList<String>();
    for (var person : people()) {
      var times = Collections.synchronizedList(new ArrayList<Long>());
      var cursor = new AtomicReference<String>();
      var failures = Collections.synchronizedList(new ArrayList<Integer>());
      long begin = System.nanoTime();
      try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
        for (int i = 0; i < 600; i++) {
          long wait = i * 100L - since(begin).toMillis();
          if (wait > 0) {
            pause(wait);
          }
          // Cứ 10 trang thì về đầu, để có cả trang đầu lẫn trang sâu.
          String from = i % 10 == 0 ? null : cursor.get();
          pool.submit(
              () -> {
                long started = System.nanoTime();
                var response = feed(person.member(), from, 10);
                times.add(since(started).toNanos() / 1000);
                if (response.statusCode() != 200) {
                  failures.add(response.statusCode());
                } else {
                  var next = body(response).path("nextCursor");
                  cursor.set(next.isNull() ? null : next.asString());
                }
              });
        }
      }
      Collections.sort(times);
      double p95 = times.get(times.size() * 95 / 100) / 1000.0;
      System.out.printf(
          "ĐO bảng tin, %s: %d trang, p50 %.1f ms, p95 %.1f ms, max %.1f ms, lỗi %d%n",
          person.name(),
          times.size(),
          times.get(times.size() / 2) / 1000.0,
          p95,
          times.getLast() / 1000.0,
          failures.size());
      assertThat(failures).isEmpty();
      if (p95 > 300) {
        slow.add(person.name() + ": " + p95);
      }
    }
    // Pool giữ kết nối lâu: sau nhiều lần một câu, PostgreSQL có thể đổi sang kế hoạch chung.
    var cold = person("1.500 người quen lâu không đăng", FeedData.authors(8501, 9000),
        FeedData.authors(9001, 10_000));
    var first = new ArrayList<Long>();
    for (int i = 0; i < 200; i++) {
      long started = System.nanoTime();
      assertThat(feed(cold.member(), null, 10).statusCode()).isEqualTo(200);
      first.add(since(started).toNanos() / 1000);
    }
    for (int from = 0; from < 200; from += 50) {
      var part = new ArrayList<>(first.subList(from, from + 50));
      Collections.sort(part);
      System.out.printf(
          "ĐO trang đầu của người lâu không đăng, lần %d tới %d: p50 %.1f ms, max %.1f ms%n",
          from + 1, from + 50, part.get(25) / 1000.0, part.getLast() / 1000.0);
    }
    assertThat(slow).isEmpty();
  }
}
