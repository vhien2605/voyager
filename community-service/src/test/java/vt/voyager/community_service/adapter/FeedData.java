package vt.voyager.community_service.adapter;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * TC-008: 200.000 bài của 10.000 người, bài thứ i đăng i giây trước. 2.000 bài mới nhất chỉ của
 * người 1 tới 8.500, nên ai chỉ quen người từ 8.501 thì không có bài nào trong đó.
 */
final class FeedData {
  private FeedData() {}

  static void load(JdbcTemplate jdbc, Instant newest) {
    jdbc.update(
        "insert into posts (id, author_id, client_post_id, body, visibility, created_at)"
            + " select md5('p' || i)::uuid, md5('a' || (1 + (i * 7919) %"
            + " case when i <= 2000 then 8500 else 10000 end))::uuid, md5('k' || i)::uuid,"
            + " 'Chuyến đi số ' || i || repeat(' rất vui', 20),"
            + " case when abs(hashtext('v' || i)) % 20 = 0 then 'ONLY_ME'"
            + " when abs(hashtext('v' || i)) % 5 = 0 then 'FRIENDS' else 'PUBLIC' end,"
            + " ?::timestamptz - i * interval '1 second' from generate_series(1, 200000) i",
        Timestamp.from(newest));
    jdbc.execute("vacuum analyze posts");
  }

  /** Cùng mã với {@code md5('a' || n)::uuid}. */
  static UUID author(int n) {
    try {
      var bytes =
          ByteBuffer.wrap(
              MessageDigest.getInstance("MD5").digest(("a" + n).getBytes(StandardCharsets.UTF_8)));
      return new UUID(bytes.getLong(), bytes.getLong());
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  static List<UUID> authors(int from, int to) {
    return IntStream.rangeClosed(from, to).mapToObj(FeedData::author).toList();
  }
}
