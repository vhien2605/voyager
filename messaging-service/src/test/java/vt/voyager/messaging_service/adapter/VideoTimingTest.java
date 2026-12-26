package vt.voyager.messaging_service.adapter;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;
import org.bson.Document;
import java.util.Date;
import java.util.List;
import java.util.UUID;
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
    var now = new Date();
    var others = new ArrayList<Document>();
    for (int i = 0; i < 100_000; i++) {
      var use = new Document("id", UUID.randomUUID()).append("askedAt", now).append("sentAt", now);
      others.add(
          new Document("_id", UUID.randomUUID()).append("uses", List.of(use)).append("rev", 0L));
    }
    collection("video_quotas").insertMany(others);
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
      collection("video_quotas")
          .updateOne(
              Filters.eq("_id", chat.a().id()),
              Updates.pull("uses", new Document("id", uuid(id))));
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
    collection("video_quotas").deleteMany(new Document());
  }

  private static void report(String name, ArrayList<Long> times) {
    Collections.sort(times);
    System.out.printf(
        "%s: p50 %.1f ms, p95 %.1f ms%n",
        name, times.get(MEASURED / 2) / 1000.0, times.get(MEASURED * 95 / 100) / 1000.0);
  }
}
