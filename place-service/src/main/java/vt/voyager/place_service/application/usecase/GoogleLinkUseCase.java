package vt.voyager.place_service.application.usecase;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;
import vt.voyager.place_service.application.port.inbound.GoogleLinkPort;
import vt.voyager.place_service.domain.exception.GoogleRateLimitedException;
import vt.voyager.place_service.domain.exception.GoogleUnavailableException;
import vt.voyager.place_service.domain.port.GooglePlaceSearch;
import vt.voyager.place_service.domain.port.TransactionRunner;
import vt.voyager.place_service.domain.repository.GoogleLinkRepository;
import vt.voyager.place_service.domain.value.GoogleLinkItem;
import vt.voyager.place_service.domain.value.GoogleLinkStatus;
import vt.voyager.place_service.domain.value.SearchArea;

/**
 * Google Link (ADR-022, FR-008): không có key thì không làm gì. Mỗi lượt tối đa 10 dòng, hai
 * request cách nhau ít nhất 1 giây. Đúng 1 kết quả thì gắn ref {@code GOOGLE} (hoặc {@code
 * CONFLICT} nếu mã đã thuộc Place khác); 0 → {@code NO_MATCH}; từ 2 → {@code AMBIGUOUS}. 429/503
 * dời phần còn lại của lô mà không tính lượt; lỗi khác tính một lượt, tới 5 thì {@code FAILED}.
 */
public class GoogleLinkUseCase implements GoogleLinkPort {
  static final int BATCH = 10;
  static final int PAGE_SIZE = 2;
  static final Duration MIN_GAP = Duration.ofSeconds(1);
  static final int MAX_ATTEMPTS = 5;
  static final Duration RETRY_AFTER_ERROR = Duration.ofSeconds(60);
  static final int MAX_ERROR = 1_000;

  private final GoogleLinkRepository links;
  private final GooglePlaceSearch search;
  private final TransactionRunner tx;
  private final Clock clock;
  private final boolean enabled;
  private final Consumer<Duration> sleeper;
  private Instant lastRequest;

  public GoogleLinkUseCase(
      GoogleLinkRepository links,
      GooglePlaceSearch search,
      TransactionRunner tx,
      Clock clock,
      boolean enabled,
      Consumer<Duration> sleeper) {
    this.links = links;
    this.search = search;
    this.tx = tx;
    this.clock = clock;
    this.enabled = enabled;
    this.sleeper = sleeper;
  }

  @Override
  public synchronized boolean runOnce() {
    if (!enabled) {
      return false;
    }
    List<GoogleLinkItem> batch = links.claimBatch(BATCH, clock.instant());
    for (int i = 0; i < batch.size(); i++) {
      GoogleLinkItem item = batch.get(i);
      if (item.name() == null || item.name().isBlank() || item.coordinates() == null) {
        links.fail(item.placeId(), item.attempts(), "ERROR tên hoặc toạ độ trống");
        continue;
      }
      pace();
      Instant now = clock.instant();
      lastRequest = now;
      List<String> ids;
      try {
        ids = search.searchIds(item.name().strip(), SearchArea.around(item.coordinates()), PAGE_SIZE);
      } catch (GoogleRateLimitedException e) {
        Instant next = e.retryAt(now);
        batch.subList(i, batch.size())
            .forEach(rest -> links.retry(rest.placeId(), rest.attempts(), next, "RATE_LIMITED " + e.getMessage()));
        return true;
      } catch (GoogleUnavailableException e) {
        countFailure(item, now, e.getMessage());
        continue;
      }
      try {
        tx.run(() -> apply(item, ids));
      } catch (RuntimeException e) {
        countFailure(item, now, e.getClass().getSimpleName() + ": " + e.getMessage());
      }
    }
    return !batch.isEmpty();
  }

  private void pace() {
    if (lastRequest == null) {
      return;
    }
    Duration wait = Duration.between(clock.instant(), lastRequest.plus(MIN_GAP));
    if (!wait.isNegative() && !wait.isZero()) {
      sleeper.accept(wait);
    }
  }

  private void apply(GoogleLinkItem item, List<String> ids) {
    if (ids.isEmpty()) {
      links.mark(item.placeId(), GoogleLinkStatus.NO_MATCH);
    } else if (ids.size() > 1) {
      links.mark(item.placeId(), GoogleLinkStatus.AMBIGUOUS);
    } else {
      String id = ids.getFirst();
      boolean taken = links.ownerOf(id).filter(owner -> !owner.equals(item.placeId())).isPresent();
      if (taken || !links.link(item.placeId(), id)) {
        links.mark(item.placeId(), GoogleLinkStatus.CONFLICT);
      }
    }
  }

  private void countFailure(GoogleLinkItem item, Instant now, String error) {
    int attempts = item.attempts() + 1;
    String message = "ERROR " + (error == null ? "unknown" : error);
    if (message.length() > MAX_ERROR) {
      message = message.substring(0, MAX_ERROR);
    }
    if (attempts >= MAX_ATTEMPTS) {
      links.fail(item.placeId(), attempts, message);
    } else {
      links.retry(item.placeId(), attempts, now.plus(RETRY_AFTER_ERROR), message);
    }
  }
}
