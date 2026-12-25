package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.Collections;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/** Thời gian của các thao tác nhóm ở cỡ lớn nhất, đo khi đã nóng; ngưỡng p95 1 giây. */
class GroupTimingTest extends GroupTestSupport {
  private static final int WARM = 10;
  private static final int MEASURED = 40;

  private void report(String name, ArrayList<Long> times) {
    Collections.sort(times);
    double p95 = times.get(times.size() * 95 / 100) / 1000.0;
    System.out.printf("ĐO %s: p50 %.1f ms, p95 %.1f ms%n", name, times.get(times.size() / 2) / 1000.0, p95);
    assertThat(p95).as(name).isLessThan(1000);
  }

  private long timed(int status, Supplier<HttpResponse<String>> request) {
    long started = System.nanoTime();
    var response = request.get();
    long taken = since(started).toNanos() / 1000;
    assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
    return taken;
  }

  @Test
  void biggestGroupsStayUnderOneSecond() {
    var a = member();
    var people = friendsOf(a, 49);
    var create = new ArrayList<Long>();
    var adding = new ArrayList<Long>();
    for (int i = 0; i < WARM + MEASURED; i++) {
      // Không để câu trả lời Messageable nhớ sẵn làm phép đo đẹp lên.
      redis.getConnectionFactory().getConnection().serverCommands().flushAll();
      long made = timed(201, () -> createGroup(a, UUID.randomUUID(), "n", ids(people)));
      var alone = newGroup(a, friendsOf(a, 2));
      var others = membersOf(alone).stream().skip(1).toList();
      for (var other : others) {
        call("DELETE", BASE + "/" + alone + "/members/" + other, a.token());
      }
      redis.getConnectionFactory().getConnection().serverCommands().flushAll();
      long added = timed(200, () -> add(a, alone, ids(people)));
      if (i >= WARM) {
        create.add(made);
        adding.add(added);
      }
    }
    report("tạo nhóm 50 người", create);
    report("thêm 49 người", adding);

    var id = newGroup(a, people);
    for (int i = 0; i < 60; i++) {
      rename(a, id, "tên " + i, i);
    }
    var page = new ArrayList<Long>();
    var view = new ArrayList<Long>();
    for (int i = 0; i < 19; i++) {
      newGroup(a, people);
    }
    var list = new ArrayList<Long>();
    for (int i = 0; i < WARM + MEASURED; i++) {
      long one = timed(200, () -> read(people.getFirst(), id, ""));
      long two = timed(200, () -> list(people.getFirst(), ""));
      long three = timed(200, () -> view(people.getFirst(), id));
      if (i >= WARM) {
        page.add(one);
        list.add(two);
        view.add(three);
      }
    }
    assertThat(body(read(a, id, "")).path("items")).hasSize(50);
    assertThat(body(list(a, "")).path("items")).hasSize(20);
    report("trang 50 System line", page);
    report("danh sách 20 nhóm", list);
    report("xem nhóm 50 người", view);
  }
}
