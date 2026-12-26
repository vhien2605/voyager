package vt.voyager.community_service.adapter.outbound.client;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;
import vt.voyager.community_service.application.dto.RankedPosts;
import vt.voyager.community_service.application.port.outbound.RankedPostsStorePort;
import vt.voyager.community_service.domain.value.UserId;

/** Một khoá mỗi người: giờ tính (micro giây, 8 byte), dấu, rồi mỗi mã 16 byte. */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisRankedPostsAdapter implements RankedPostsStorePort {
  // So giờ và ghi trong một script: hai lần tính xong cùng lúc thì bản tính trước không đè được bản
  // tính sau (đọc rồi mới ghi là lost update).
  private static final RedisScript<Long> SAVE =
      RedisScript.of(
          """
          local old = redis.call('GETRANGE', KEYS[1], 0, 7)
          if #old == 8 and struct.unpack('>i8', old) > (struct.unpack('>i8', ARGV[1])) then
            return 0
          end
          redis.call('SET', KEYS[1], ARGV[1], 'PX', ARGV[2])
          return 1
          """,
          Long.class);

  private final RedisTemplate<String, byte[]> binaryRedis;

  @Override
  public Optional<RankedPosts> find(UserId user) {
    try {
      return Optional.ofNullable(binaryRedis.opsForValue().get(key(user)))
          .map(RedisRankedPostsAdapter::decode);
    } catch (DataAccessException e) {
      log.debug("Không đọc được thứ tự đề xuất");
      return Optional.empty();
    }
  }

  @Override
  public void save(UserId user, RankedPosts ranked) {
    try {
      binaryRedis.execute(
          SAVE,
          List.of(key(user)),
          encode(ranked),
          Long.toString(RankedPosts.KEEP.toMillis()).getBytes(StandardCharsets.US_ASCII));
    } catch (DataAccessException e) {
      log.debug("Không lưu được thứ tự đề xuất");
    }
  }

  private static byte[] encode(RankedPosts ranked) {
    var buffer = ByteBuffer.allocate(8 + RankedPosts.MARK_LENGTH + 16 * ranked.ids().size());
    buffer.putLong(ChronoUnit.MICROS.between(Instant.EPOCH, ranked.rankedAt()));
    buffer.put(ranked.mark().getBytes(StandardCharsets.US_ASCII));
    for (var id : ranked.ids()) {
      buffer.putLong(id.getMostSignificantBits());
      buffer.putLong(id.getLeastSignificantBits());
    }
    return buffer.array();
  }

  private static RankedPosts decode(byte[] value) {
    var buffer = ByteBuffer.wrap(value);
    var rankedAt = Instant.EPOCH.plus(buffer.getLong(), ChronoUnit.MICROS);
    var mark = new byte[RankedPosts.MARK_LENGTH];
    buffer.get(mark);
    var ids = new UUID[buffer.remaining() / 16];
    for (int i = 0; i < ids.length; i++) {
      ids[i] = new UUID(buffer.getLong(), buffer.getLong());
    }
    return new RankedPosts(List.of(ids), rankedAt, new String(mark, StandardCharsets.US_ASCII));
  }

  private static String key(UserId user) {
    return "community:feed:ranked:" + user.value();
  }
}
