package vt.voyager.messaging_service.adapter.inbound.facade;

import com.mongodb.MongoException;
import com.mongodb.MongoServerException;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Mọi giao dịch ghi đi qua đây. MongoDB không chờ khoá mà từ chối bên đến sau, nên ghi vào cùng một
 * cuộc trò chuyện xếp hàng trong bộ nhớ, và giao dịch bị từ chối thì chạy lại. Chạy nhiều bản của
 * service vẫn đúng nhờ {@code lock()} và unique index, chỉ chạy lại nhiều hơn.
 */
@Component
@RequiredArgsConstructor
public class ConversationTurns {
  private static final Duration BUDGET = Duration.ofSeconds(2);
  private static final Duration PAUSE = Duration.ofMillis(5);

  private static final class Turn {
    private final ReentrantLock lock = new ReentrantLock(true);
    private int users;
  }

  private final TransactionTemplate transaction;

  /** Chỉ giữ cuộc đang có người ghi hoặc chờ; {@code users} chỉ đổi trong compute. */
  private final ConcurrentHashMap<UUID, Turn> turns = new ConcurrentHashMap<>();

  /**
   * Ghi vào một cuộc trò chuyện: chờ tới lượt của cuộc đó, chạy trong một giao dịch, đụng người khác
   * thì chạy lại cả {@code work}. Quá 2 giây thì ném {@code CannotAcquireLockException} (API trả 409).
   */
  public <T> T call(UUID conversation, Supplier<T> work) {
    long deadline = System.nanoTime() + BUDGET.toNanos();
    var turn =
        turns.compute(
            conversation,
            (id, found) -> {
              var it = found == null ? new Turn() : found;
              it.users++;
              return it;
            });
    boolean mine = false;
    try {
      mine = turn.lock.tryLock(BUDGET.toNanos(), TimeUnit.NANOSECONDS);
      if (!mine) {
        throw busy(null);
      }
      return attempt(work, deadline);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw busy(e);
    } finally {
      if (mine) {
        turn.lock.unlock();
      }
      turns.computeIfPresent(conversation, (id, it) -> --it.users == 0 ? null : it);
    }
  }

  public void run(UUID conversation, Runnable work) {
    call(conversation, asSupplier(work));
  }

  /** Ghi không gắn với một cuộc trò chuyện có sẵn: chỉ giao dịch và chạy lại. */
  public <T> T call(Supplier<T> work) {
    return attempt(work, System.nanoTime() + BUDGET.toNanos());
  }

  public void run(Runnable work) {
    call(asSupplier(work));
  }

  private <T> T attempt(Supplier<T> work, long deadline) {
    var retries =
        new RetryTemplate(
            RetryPolicy.builder()
                .maxRetries(Long.MAX_VALUE)
                .delay(PAUSE)
                .jitter(PAUSE)
                .predicate(e -> conflict(e) && System.nanoTime() < deadline)
                .build());
    Supplier<T> once = () -> transaction.execute(status -> work.get());
    try {
      return retries.invoke(once);
    } catch (RuntimeException e) {
      if (conflict(e)) {
        throw busy(e);
      }
      throw e;
    }
  }

  /**
   * Đụng giao dịch khác hoặc trùng unique index. Lỗi mạng trong giao dịch cũng mang nhãn
   * TransientTransactionError nhưng không phải từ server, nên đi thẳng ra (503). Commit không rõ kết
   * quả không mang nhãn này: không chạy lại.
   */
  private static boolean conflict(Throwable error) {
    for (var it = error; it != null; it = it.getCause()) {
      if (it instanceof DuplicateKeyException) {
        return true;
      }
      if (it instanceof MongoException mongo
          && mongo.hasErrorLabel(MongoException.TRANSIENT_TRANSACTION_ERROR_LABEL)) {
        return it instanceof MongoServerException;
      }
    }
    return false;
  }

  private static CannotAcquireLockException busy(Throwable cause) {
    return new CannotAcquireLockException("Cuộc trò chuyện đang bận", cause);
  }

  private static <T> Supplier<T> asSupplier(Runnable work) {
    return () -> {
      work.run();
      return null;
    };
  }
}
