package vt.voyager.community_service.adapter;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import vt.voyager.community_service.domain.value.Hashtags;

/** Ghi thẳng bài và tương tác vào database, kể cả bài đang chờ mà API chưa tạo ra được. */
abstract class SearchTestSupport extends PostTestSupport {

  private static int forgotten;

  /** Cho danh sách tài khoản bị khoá đang nhớ hết hạn; mỗi lần đi xa hơn lần trước. */
  static void forgetLocked() {
    CLOCK.advance(Duration.ofSeconds(61L * ++forgotten));
  }

  static OffsetDateTime ago(Duration step) {
    return Instant.now().minus(step).truncatedTo(ChronoUnit.MICROS).atOffset(ZoneOffset.UTC);
  }

  UUID written(Member author, String text, String visibility, Duration age) {
    var id = UUID.randomUUID();
    var at = ago(age);
    jdbc.update(
        "insert into posts (id, author_id, client_post_id, body, visibility, created_at)"
            + " values (?, ?, gen_random_uuid(), ?, ?, ?)",
        id,
        author.id(),
        text,
        visibility,
        at);
    for (var tag : Hashtags.of(text)) {
      jdbc.update("insert into post_hashtags (tag, post_id, created_at) values (?, ?, ?)", tag, id, at);
    }
    return id;
  }

  UUID written(Member author, String text) {
    return written(author, text, "PUBLIC", Duration.ZERO);
  }

  void unpublished(UUID post) {
    jdbc.update("update posts set published = false where id = ?", post);
  }

  void reacted(UUID post, Member who, Duration age) {
    reacted(post, post, who, age);
  }

  void reacted(UUID post, UUID target, Member who, Duration age) {
    jdbc.update(
        "insert into reactions (target_id, user_id, post_id, kind, created_at)"
            + " values (?, ?, ?, 'LIKE', ?)",
        target,
        who.id(),
        post,
        ago(age));
  }

  UUID commented(UUID post, Member who, Duration age) {
    var id = UUID.randomUUID();
    jdbc.update(
        "insert into post_comments (id, post_id, author_id, client_comment_id, body, created_at)"
            + " values (?, ?, ?, gen_random_uuid(), 'hay', ?)",
        id,
        post,
        who.id(),
        ago(age));
    return id;
  }

  UUID sharedBy(UUID original, Member who, Duration age) {
    var id = written(who, "", "PUBLIC", age);
    jdbc.update("update posts set shared_post_id = ? where id = ?", original, id);
    return id;
  }

  /** Chữ ngẫu nhiên để thẻ và từ của test này không đụng test khác. */
  static String unique() {
    var id = UUID.randomUUID().toString();
    var letters = new StringBuilder("q");
    for (int i = 0; i < 8; i++) {
      letters.append((char) ('g' + Character.digit(id.charAt(i), 16)));
    }
    return letters.toString();
  }
}
