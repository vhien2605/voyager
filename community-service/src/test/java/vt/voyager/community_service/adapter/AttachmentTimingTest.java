package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/** Thời gian của ba thao tác có file, đo khi đã nóng; chỉ in số để so, không đặt ngưỡng. */
class AttachmentTimingTest extends AttachmentTestSupport {
  private static final int WARM = 20;
  private static final int MEASURED = 100;

  private void measure(String name, int status, Supplier<HttpResponse<String>> request) {
    var times = new ArrayList<Long>();
    for (int i = 0; i < WARM + MEASURED; i++) {
      long started = System.nanoTime();
      var response = request.get();
      if (i >= WARM) {
        times.add(since(started).toNanos() / 1000);
      }
      assertThat(response.statusCode()).isEqualTo(status);
    }
    Collections.sort(times);
    System.out.printf(
        "%s: p50 %.1f ms, p95 %.1f ms%n",
        name, times.get(MEASURED / 2) / 1000.0, times.get(MEASURED * 95 / 100) / 1000.0);
  }

  @Test
  void pageLinksAndSending() {
    var chat = chat();
    jdbc.update(
        "insert into messages"
            + " (conversation_id, seq, sender_id, client_message_id, kind, body, sent_at)"
            + " select ?::uuid, n, ?, gen_random_uuid(), 'TEXT', '', now()"
            + " from generate_series(1, 50) n",
        chat.id(),
        chat.a().id());
    jdbc.update(
        "insert into message_attachments (id, conversation_id, seq, position, owner_id, kind,"
            + " status, object_key, asset_id, width, height, created_at)"
            + " select gen_random_uuid(), ?::uuid, n, p, ?, 'IMAGE', 'READY', 'chat/x',"
            + " gen_random_uuid(), 2048, 1536, now()"
            + " from generate_series(1, 50) n, generate_series(1, 10) p",
        chat.id(),
        chat.a().id());
    jdbc.update("update conversations set last_seq = 50 where id = ?::uuid", chat.id());

    measure("Trang 50 tin, mỗi tin 10 ảnh", 200, () -> read(chat.b(), chat.id(), ""));
    measure("Xin 10 link tải lên", 201, () -> requestPictures(chat.a(), chat.id(), 10));

    var times = new ArrayList<Long>();
    for (int i = 0; i < WARM + MEASURED; i++) {
      CLOCK.advance(Duration.ofSeconds(2));
      var ids = uploaded(chat.a(), chat.id(), 10);
      long started = System.nanoTime();
      var response = sendFiles(chat.a(), chat.id(), null, ids);
      if (i >= WARM) {
        times.add(since(started).toNanos() / 1000);
      }
      assertThat(response.statusCode()).isEqualTo(201);
    }
    Collections.sort(times);
    System.out.printf(
        "Gửi 10 ảnh đã tải lên: p50 %.1f ms, p95 %.1f ms%n",
        times.get(MEASURED / 2) / 1000.0, times.get(MEASURED * 95 / 100) / 1000.0);
  }
}
