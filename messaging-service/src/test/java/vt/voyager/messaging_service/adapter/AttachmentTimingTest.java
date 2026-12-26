package vt.voyager.messaging_service.adapter;

import com.mongodb.client.model.Updates;
import org.bson.Document;
import java.util.Date;
import java.time.Instant;
import java.util.UUID;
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
    var messages = new ArrayList<Document>();
    var files = new ArrayList<Document>();
    var now = Instant.now();
    for (int n = 1; n <= 50; n++) {
      messages.add(
          messageDocument(chat.id(), n, chat.a().id(), "TEXT", new Document("text", ""), now));
      for (int p = 1; p <= 10; p++) {
        files.add(
            new Document("_id", UUID.randomUUID())
                .append("conversationId", uuid(chat.id()))
                .append("seq", (long) n)
                .append("position", p)
                .append("ownerId", chat.a().id())
                .append("kind", "IMAGE")
                .append("status", "READY")
                .append("objectKey", "chat/x")
                .append("assetId", UUID.randomUUID())
                .append("width", 2048)
                .append("height", 1536)
                .append("requestedAt", Date.from(now))
                .append("rev", 0L));
      }
    }
    collection("messages").insertMany(messages);
    collection("attachments").insertMany(files);
    updateConversation(chat.id(), Updates.set("lastSeq", 50L));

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
