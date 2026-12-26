package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/** TC-008 trên 200.000 bài; phần đo giờ chỉ chạy với {@code -Dtiming=true} (ba phút). */
class FeedScaleTest extends FeedTestSupport {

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
    jdbc.update("delete from posts");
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
      var circle = expected(person, true, 300);
      var shown = new ArrayList<UUID>();
      String cursor = null;
      Page page;
      do {
        page = page(feed(person.member(), cursor, 20));
        if (!page.section().equals("CIRCLE")) {
          break;
        }
        shown.addAll(page.ids());
        cursor = page.next();
      } while (shown.size() < 300);

      assertThat(shown).as(person.name()).containsExactlyElementsOf(circle);
      if (circle.size() < 300) {
        var others = expected(person, false, 40);
        var second = page(feed(person.member(), page.next(), 20));
        assertThat(page.ids()).as(person.name()).containsExactlyElementsOf(others.subList(0, 20));
        assertThat(second.ids()).containsExactlyElementsOf(others.subList(20, 40));
      }
    }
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
