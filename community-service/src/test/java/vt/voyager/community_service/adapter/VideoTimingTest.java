package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import org.junit.jupiter.api.Test;

/** Thời gian xin một video khi video_sends có 100.000 dòng của người khác. */
class VideoTimingTest extends VideoTestSupport {
  private static final int WARM = 20;
  private static final int MEASURED = 100;

  @Test
  void askingForAVideo() {
    var chat = chat();
    jdbc.update(
        "insert into video_sends (attachment_id, owner_id, requested_at, sent_at)"
            + " select gen_random_uuid(), gen_random_uuid(), now(), now()"
            + " from generate_series(1, 100000)");
    jdbc.execute("analyze video_sends");
    // 20 dòng của người này: 19 còn tính, 1 đã hết hạn.
    sentUses(chat.a(), 19);
    uses(chat.a(), 1, Duration.ofHours(2), null);

    var times = new ArrayList<Long>();
    for (int i = 0; i < WARM + MEASURED; i++) {
      long started = System.nanoTime();
      var response = requestVideo(chat.a(), chat.id());
      if (i >= WARM) {
        times.add(since(started).toNanos() / 1000);
      }
      assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
      var id = body(response).path("items").get(0).path("attachmentId").asString();
      jdbc.update("delete from video_sends where attachment_id = ?::uuid", id);
    }
    report("Xin một video", times);

    sentUses(chat.a(), 1);
    times.clear();
    for (int i = 0; i < WARM + MEASURED; i++) {
      long started = System.nanoTime();
      var response = requestVideo(chat.a(), chat.id());
      if (i >= WARM) {
        times.add(since(started).toNanos() / 1000);
      }
      assertThat(response.statusCode()).isEqualTo(429);
    }
    report("Xin khi đã đủ 20 (429)", times);
    jdbc.update("delete from video_sends");
  }

  private static void report(String name, ArrayList<Long> times) {
    Collections.sort(times);
    System.out.printf(
        "%s: p50 %.1f ms, p95 %.1f ms%n",
        name, times.get(MEASURED / 2) / 1000.0, times.get(MEASURED * 95 / 100) / 1000.0);
  }
}
