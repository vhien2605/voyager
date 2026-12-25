package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;

/** Gọi API cho video và dựng sẵn lượt gửi video trong video_sends. */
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
    var now = CLOCK.instant().truncatedTo(ChronoUnit.MICROS);
    for (int i = 0; i < count; i++) {
      jdbc.update(
          "insert into video_sends (attachment_id, owner_id, requested_at, sent_at)"
              + " values (gen_random_uuid(), ?, ?, ?)",
          owner.id(),
          now.minus(askedAgo).atOffset(ZoneOffset.UTC),
          sentAgo == null ? null : now.minus(sentAgo).atOffset(ZoneOffset.UTC));
    }
  }

  void sentUses(Member owner, int count) {
    uses(owner, count, Duration.ofHours(2), Duration.ofHours(2));
  }

  long useCount(Member owner) {
    return jdbc.queryForObject(
        "select count(*) from video_sends where owner_id = ?", Long.class, owner.id());
  }

  Map<String, Object> use(String attachment) {
    var rows =
        jdbc.queryForList(
            "select requested_at, sent_at from video_sends where attachment_id = ?::uuid",
            attachment);
    return rows.isEmpty() ? null : rows.getFirst();
  }

  Instant useTime(String attachment, String column) {
    var time = (java.sql.Timestamp) use(attachment).get(column);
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
