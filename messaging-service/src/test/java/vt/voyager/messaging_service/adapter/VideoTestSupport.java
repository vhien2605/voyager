package vt.voyager.messaging_service.adapter;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.UpdateOptions;
import com.mongodb.client.model.Updates;
import java.util.ArrayList;
import java.util.Date;
import java.util.UUID;
import org.bson.Document;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;

/** Gọi API cho video và dựng sẵn lượt gửi video trong video_quotas. */
abstract class VideoTestSupport extends GroupTestSupport {
  static final long HUNDRED_MIB = 100L * 1024 * 1024;

  @Autowired ApplicationContext context;

  @AfterEach
  void realTime() {
    CLOCK.reset();
  }

  static String video(long size) {
    return file("VIDEO", "video/mp4", size);
  }

  HttpResponse<String> requestVideo(Member me, String conversation) {
    return requestUploads(me, conversation, video(PICTURE.length));
  }

  /** Xin link cho một video, chưa tải gì. */
  String askedVideo(Member me, String conversation) {
    var response = requestVideo(me, conversation);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    return body(response).path("items").get(0).path("attachmentId").asString();
  }

  String uploadedVideo(Member me, String conversation) {
    var response = requestVideo(me, conversation);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    var item = body(response).path("items").get(0);
    assertThat(put(item.path("uploadUrl").asString(), "video/mp4", PICTURE)).isEqualTo(200);
    return item.path("attachmentId").asString();
  }

  /** Lượt đã xin cách đây {@code askedAgo}; {@code sentAgo} null là chưa gửi. */
  void uses(Member owner, int count, Duration askedAgo, Duration sentAgo) {
    var now = CLOCK.instant().truncatedTo(ChronoUnit.MILLIS);
    var uses = new ArrayList<Document>();
    for (int i = 0; i < count; i++) {
      var use =
          new Document("id", UUID.randomUUID()).append("askedAt", Date.from(now.minus(askedAgo)));
      if (sentAgo != null) {
        use.append("sentAt", Date.from(now.minus(sentAgo)));
      }
      uses.add(use);
    }
    collection("video_quotas")
        .updateOne(
            Filters.eq("_id", owner.id()),
            Updates.combine(Updates.pushEach("uses", uses), Updates.setOnInsert("rev", 0L)),
            new UpdateOptions().upsert(true));
  }

  void sentUses(Member owner, int count) {
    uses(owner, count, Duration.ofHours(2), Duration.ofHours(2));
  }

  long useCount(Member owner) {
    var quota = collection("video_quotas").find(Filters.eq("_id", owner.id())).first();
    return quota == null ? 0 : quota.getList("uses", Document.class).size();
  }

  /** Lượt của một file: {@code askedAt} và {@code sentAt}; {@code null} khi không còn. */
  Document use(String attachment) {
    var id = uuid(attachment);
    var quota = collection("video_quotas").find(Filters.eq("uses.id", id)).first();
    return quota == null
        ? null
        : quota.getList("uses", Document.class).stream()
            .filter(it -> id.equals(it.get("id")))
            .findFirst()
            .orElseThrow();
  }

  Instant useTime(String attachment, String column) {
    var time = use(attachment).getDate(column.equals("sent_at") ? "sentAt" : "askedAt");
    return time == null ? null : time.toInstant();
  }

  Instant retryAt(HttpResponse<String> response) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(429);
    assertThat(code(response)).isEqualTo("VIDEO_LIMIT");
    return Instant.parse(body(response).path("retryAt").asString());
  }

  void cleanUp() {
    ReflectionTestUtils.invokeMethod(context.getBean("attachmentCleanupJob"), "run");
  }

  /** Người gửi và hai người bạn: hai cuộc trò chuyện của cùng một người. */
  String secondChat(Member me) {
    var friend = friendOf(me, "Chi");
    var response = open(me, friend.id());
    assertThat(response.statusCode()).as(response.body()).isLessThan(300);
    return body(response).path("id").asString();
  }

  static List<Integer> codes(List<HttpResponse<String>> answers) {
    return answers.stream().map(HttpResponse::statusCode).toList();
  }
}
