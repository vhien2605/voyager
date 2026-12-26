package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import vt.voyager.community_service.domain.value.PostVisibility;

/** TC-017 phần cảm xúc: 100 người cùng bày tỏ một bài 5.000 ký tự, rồi 40 người cùng bỏ. */
class HotPostReactionTest extends ReactionTestSupport {
  private final List<Long> millis = Collections.synchronizedList(new ArrayList<>());

  private Callable<Integer> timed(Callable<Integer> call) {
    return () -> {
      long started = System.nanoTime();
      var status = call.call();
      millis.add(since(started).toMillis());
      return status;
    };
  }

  @Test
  void sixtyRemainAfterAHundredSetAndFortyTakeBack() throws Exception {
    var a = named("An");
    var people = IntStream.range(0, 100).mapToObj(i -> member()).toList();
    var kinds = new String[] {"LIKE", "LOVE", "HAHA", "WOW", "SAD", "ANGRY"};
    for (int round = 0; round < 50; round++) {
      CLOCK.advance(Duration.ofSeconds(61));
      UUID post = stored(a, PostVisibility.PUBLIC);
      jdbc.update("update posts set body = repeat('ă', 5000) where id = ?", post);

      var set = new ArrayList<Callable<Integer>>();
      for (int i = 0; i < 100; i++) {
        var person = people.get(i);
        var kind = kinds[i % 6];
        set.add(timed(() -> react(person, post, kind).statusCode()));
      }
      assertThat(together(set)).as("vòng " + round).containsOnly(200);
      var back =
          people.subList(0, 40).stream()
              .map(person -> timed(() -> unreact(person, post).statusCode()))
              .toList();
      assertThat(together(back)).as("vòng " + round).containsOnly(200);

      assertThat(rows(post)).as("vòng " + round).isEqualTo(60);
      assertThat(counted(post)).as("vòng " + round).isEqualTo(60);
      assertThat(drift(post)).as("vòng " + round).isEmpty();
    }
    Collections.sort(millis);
    long p95 = millis.get(millis.size() * 95 / 100);
    System.out.println(
        "ĐO TC-017 cảm xúc: "
            + millis.size()
            + " lời gọi, p50 "
            + millis.get(millis.size() / 2)
            + " ms, p95 "
            + p95
            + " ms, lâu nhất "
            + millis.getLast()
            + " ms");
    assertThat(p95).isLessThan(1000);
  }
}
