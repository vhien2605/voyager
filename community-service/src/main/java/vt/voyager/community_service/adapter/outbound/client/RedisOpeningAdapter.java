package vt.voyager.community_service.adapter.outbound.client;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;
import vt.voyager.community_service.application.dto.Opening;
import vt.voyager.community_service.application.port.outbound.OpeningStorePort;
import vt.voyager.community_service.domain.value.UserId;

/**
 * Opening lưu dạng nhị phân (1.500 người quen và 500 mã khoảng 32 KB), kèm một sorted set mỗi người
 * để biết cái nào cũ nhất. Khoá có mã người đọc, nên mã Opening của người khác không đọc được gì.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisOpeningAdapter implements OpeningStorePort {
  private static final Duration TTL = Duration.ofMinutes(30);
  private static final int MAX = 5;

  // Lưu và bỏ cái cũ nhất trong một script nguyên tử: hai máy mở cùng lúc không để lại quá 5 (nếu
  // đếm rồi mới ghi thì cả hai cùng thấy còn chỗ: write skew). Cái đã hết hạn không được tính.
  private static final RedisScript<Long> SAVE =
      RedisScript.of(
          """
          for _, id in ipairs(redis.call('ZRANGE', KEYS[1], 0, -1)) do
            if redis.call('EXISTS', ARGV[5] .. id) == 0 then redis.call('ZREM', KEYS[1], id) end
          end
          local time = redis.call('TIME')
          redis.call('SET', KEYS[2], ARGV[1], 'PX', ARGV[3])
          redis.call('ZADD', KEYS[1], time[1] * 1000000 + time[2], ARGV[2])
          for _, id in ipairs(redis.call('ZRANGE', KEYS[1], 0, -(tonumber(ARGV[4]) + 1))) do
            redis.call('DEL', ARGV[5] .. id)
            redis.call('ZREM', KEYS[1], id)
          end
          redis.call('PEXPIRE', KEYS[1], ARGV[3])
          return 0
          """,
          Long.class);

  /** Đọc và gia hạn cùng lúc, cả sorted set, để nó không hết hạn trước Opening còn sống. */
  private static final RedisScript<byte[]> READ =
      RedisScript.of(
          """
          local value = redis.call('GETEX', KEYS[1], 'PX', ARGV[1])
          if value then redis.call('PEXPIRE', KEYS[2], ARGV[1]) end
          return value
          """,
          byte[].class);

  private final RedisTemplate<String, byte[]> binaryRedis;

  @Override
  public boolean available(UserId user) {
    try {
      binaryRedis.hasKey(index(user));
      return true;
    } catch (DataAccessException e) {
      log.debug("Redis chưa trả lời, không chụp Opening");
      return false;
    }
  }

  @Override
  public Optional<UUID> save(UserId user, Opening opening) {
    var id = UUID.randomUUID();
    try {
      binaryRedis.execute(
          SAVE,
          List.of(index(user), prefix(user) + id),
          encode(opening),
          bytes(id.toString()),
          bytes(Long.toString(TTL.toMillis())),
          bytes(Integer.toString(MAX)),
          bytes(prefix(user)));
      return Optional.of(id);
    } catch (DataAccessException e) {
      log.debug("Không lưu được Opening");
      return Optional.empty();
    }
  }

  @Override
  public Optional<Opening> read(UserId user, UUID opening) {
    try {
      byte[] value =
          binaryRedis.execute(
              READ,
              List.of(prefix(user) + opening, index(user)),
              bytes(Long.toString(TTL.toMillis())));
      return Optional.ofNullable(value).map(RedisOpeningAdapter::decode);
    } catch (DataAccessException e) {
      log.debug("Không đọc được Opening");
      return Optional.empty();
    }
  }

  // Giờ mở (micro giây), công tắc, rồi ba danh sách: số mã (4 byte) và mỗi mã 16 byte.
  private static byte[] encode(Opening opening) {
    var people =
        opening.acquaintances().stream().map(UserId::value).collect(Collectors.toList());
    var lists = List.<Collection<UUID>>of(people, opening.seen(), opening.recommended());
    var buffer =
        ByteBuffer.allocate(9 + lists.stream().mapToInt(it -> 4 + 16 * it.size()).sum());
    buffer.putLong(ChronoUnit.MICROS.between(Instant.EPOCH, opening.openedAt()));
    buffer.put((byte) (opening.personalized() ? 1 : 0));
    for (var list : lists) {
      buffer.putInt(list.size());
      for (var id : list) {
        buffer.putLong(id.getMostSignificantBits());
        buffer.putLong(id.getLeastSignificantBits());
      }
    }
    return buffer.array();
  }

  private static Opening decode(byte[] value) {
    var buffer = ByteBuffer.wrap(value);
    var openedAt = Instant.EPOCH.plus(buffer.getLong(), ChronoUnit.MICROS);
    boolean personalized = buffer.get() == 1;
    var acquaintances =
        read(buffer).stream().map(UserId::new).collect(Collectors.toUnmodifiableSet());
    var seen = new LinkedHashSet<>(read(buffer));
    return new Opening(openedAt, acquaintances, seen, read(buffer), personalized);
  }

  private static List<UUID> read(ByteBuffer buffer) {
    var ids = new UUID[buffer.getInt()];
    for (int i = 0; i < ids.length; i++) {
      ids[i] = new UUID(buffer.getLong(), buffer.getLong());
    }
    return List.of(ids);
  }

  private static byte[] bytes(String text) {
    return text.getBytes(StandardCharsets.US_ASCII);
  }

  private static String index(UserId user) {
    return "community:feed:openings:" + user.value();
  }

  private static String prefix(UserId user) {
    return "community:feed:opening:" + user.value() + ":";
  }
}
