package vt.voyager.place_service.application.usecase;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import vt.voyager.place_service.application.port.inbound.CommonsPhotoPort;
import vt.voyager.place_service.domain.exception.CommonsRateLimitedException;
import vt.voyager.place_service.domain.exception.CommonsUnavailableException;
import vt.voyager.place_service.domain.port.CommonsClient;
import vt.voyager.place_service.domain.port.TransactionRunner;
import vt.voyager.place_service.domain.repository.PhotoCandidateRepository;
import vt.voyager.place_service.domain.value.CommonsFile;
import vt.voyager.place_service.domain.value.CommonsFileName;
import vt.voyager.place_service.domain.value.PhotoCandidate;
import vt.voyager.place_service.domain.value.PhotoDecision;

/**
 * CommonsPhotoResolver (ADR-019): mỗi lượt gửi tối đa một lô 50 tên file, hai lô cách nhau ít nhất
 * 2 giây. 429/503 dời cả lô theo {@code Retry-After} mà không tính lượt (RULE-18); lỗi khác tính
 * một lượt, tới lượt thứ 5 thì {@code FAILED} (RULE-19). Mỗi ứng viên ghi trong transaction riêng;
 * vị trí được tính lại từ DB nên hai ứng viên của cùng Place trong một lô không trùng vị trí.
 */
public class CommonsPhotoResolverUseCase implements CommonsPhotoPort {
  static final int BATCH = 50;
  static final Duration MIN_GAP = Duration.ofSeconds(2);
  static final int MAX_ATTEMPTS = 5;
  static final Duration RETRY_AFTER_ERROR = Duration.ofSeconds(60);
  static final int MAX_ERROR = 1_000;

  private final PhotoCandidateRepository queue;
  private final CommonsClient client;
  private final TransactionRunner tx;
  private final Clock clock;
  private final int maxPerPlace;
  private final List<String> allowedPrefixes;
  private final Supplier<UUID> ids;
  private final int batchSize;
  private Instant lastRequest;

  public CommonsPhotoResolverUseCase(
      PhotoCandidateRepository queue,
      CommonsClient client,
      TransactionRunner tx,
      Clock clock,
      int maxPerPlace,
      List<String> allowedPrefixes,
      Supplier<UUID> ids) {
    this(queue, client, tx, clock, maxPerPlace, allowedPrefixes, ids, BATCH);
  }

  /** {@code batchSize} nhỏ hơn 50 chỉ dùng trong test thứ tự nguồn. */
  public CommonsPhotoResolverUseCase(
      PhotoCandidateRepository queue,
      CommonsClient client,
      TransactionRunner tx,
      Clock clock,
      int maxPerPlace,
      List<String> allowedPrefixes,
      Supplier<UUID> ids,
      int batchSize) {
    this.queue = queue;
    this.client = client;
    this.tx = tx;
    this.clock = clock;
    this.maxPerPlace = maxPerPlace;
    this.allowedPrefixes = List.copyOf(allowedPrefixes);
    this.ids = ids;
    this.batchSize = batchSize;
  }

  @Override
  public synchronized boolean runOnce() {
    Instant now = clock.instant();
    if (lastRequest != null && now.isBefore(lastRequest.plus(MIN_GAP))) {
      return false;
    }
    // FR-007: Curated Photo nào đã có Place thì vào hàng đợi trước khi lấy lô.
    queue.enqueueCurated(now);
    List<PhotoCandidate> batch = queue.claimBatch(batchSize, now);
    if (batch.isEmpty()) {
      return false;
    }
    Set<CommonsFileName> files = new LinkedHashSet<>();
    batch.forEach(c -> files.add(c.file()));
    lastRequest = now;
    Map<CommonsFileName, CommonsFile> found;
    try {
      found = client.fetch(files);
    } catch (CommonsRateLimitedException e) {
      Instant next = e.retryAt(now);
      batch.forEach(c -> queue.retry(c.id(), c.attempts(), next, "RATE_LIMITED " + e.getMessage()));
      return true;
    } catch (CommonsUnavailableException e) {
      batch.forEach(c -> countFailure(c, now, e.getMessage()));
      return true;
    }
    for (PhotoCandidate candidate : batch) {
      try {
        tx.run(() -> apply(candidate, found.get(candidate.file())));
      } catch (RuntimeException e) {
        countFailure(candidate, now, e.getClass().getSimpleName() + ": " + e.getMessage());
      }
    }
    return true;
  }

  private void apply(PhotoCandidate candidate, CommonsFile file) {
    PhotoDecision decision =
        PhotoDecision.decide(
            file,
            queue.existingPhotos(candidate.placeId()),
            candidate.source(),
            candidate.positionHint(),
            maxPerPlace,
            allowedPrefixes);
    switch (decision) {
      case PhotoDecision.Accept accept ->
          queue.resolve(candidate.id(), candidate.placeId(), ids.get(), accept.photo());
      case PhotoDecision.Reject reject -> queue.reject(candidate.id(), reject.reason());
    }
  }

  private void countFailure(PhotoCandidate candidate, Instant now, String error) {
    int attempts = candidate.attempts() + 1;
    String message = "ERROR " + (error == null ? "unknown" : error);
    if (message.length() > MAX_ERROR) {
      message = message.substring(0, MAX_ERROR);
    }
    if (attempts >= MAX_ATTEMPTS) {
      queue.fail(candidate.id(), attempts, message);
    } else {
      queue.retry(candidate.id(), attempts, now.plus(RETRY_AFTER_ERROR), message);
    }
  }
}
