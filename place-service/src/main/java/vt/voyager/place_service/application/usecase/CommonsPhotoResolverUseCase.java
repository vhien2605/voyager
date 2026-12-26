package vt.voyager.place_service.application.usecase;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import vt.voyager.place_service.application.port.inbound.CommonsPhotoPort;
import vt.voyager.place_service.domain.exception.CommonsRateLimitedException;
import vt.voyager.place_service.domain.exception.CommonsUnavailableException;
import vt.voyager.place_service.domain.port.CommonsCategoryClient;
import vt.voyager.place_service.domain.port.CommonsClient;
import vt.voyager.place_service.domain.port.TransactionRunner;
import vt.voyager.place_service.domain.repository.PhotoCandidateRepository;
import vt.voyager.place_service.domain.repository.PhotoCategoryRepository;
import vt.voyager.place_service.domain.value.CommonsFile;
import vt.voyager.place_service.domain.value.CommonsFileName;
import vt.voyager.place_service.domain.value.PhotoCandidate;
import vt.voyager.place_service.domain.value.PhotoCandidateSource;
import vt.voyager.place_service.domain.value.PhotoCategory;
import vt.voyager.place_service.domain.value.PhotoDecision;

/**
 * CommonsPhotoResolver (ADR-019): mỗi lượt gửi tối đa một lô 50 tên file, hai lô cách nhau ít nhất
 * 2 giây. 429/503 dời cả lô theo {@code Retry-After} mà không tính lượt (RULE-18); lỗi khác tính
 * một lượt, tới lượt thứ 5 thì {@code FAILED} (RULE-19). Mỗi ứng viên ghi trong transaction riêng;
 * vị trí được tính lại từ DB nên hai ứng viên của cùng Place trong một lô không trùng vị trí.
 *
 * <p>Photo Category đến hạn được ưu tiên (ADR-024): lượt đó chỉ gửi một request liệt kê tối đa 50
 * file mới nhất của category, mỗi file thành Photo Candidate {@code COMMONS_CATEGORY}; lỗi theo
 * cùng RULE-18/19.
 */
public class CommonsPhotoResolverUseCase implements CommonsPhotoPort {
  static final int BATCH = 50;
  static final Duration MIN_GAP = Duration.ofSeconds(2);
  static final int MAX_ATTEMPTS = 5;
  static final Duration RETRY_AFTER_ERROR = Duration.ofSeconds(60);
  static final int MAX_ERROR = 1_000;

  private final PhotoCandidateRepository queue;
  private final PhotoCategoryRepository categories;
  private final CommonsClient client;
  private final CommonsCategoryClient categoryClient;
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
    this(queue, NoPhotoCategories.INSTANCE, client, NO_CATEGORY_CLIENT, tx, clock, maxPerPlace, allowedPrefixes, ids, batchSize);
  }

  public CommonsPhotoResolverUseCase(
      PhotoCandidateRepository queue,
      PhotoCategoryRepository categories,
      CommonsClient client,
      CommonsCategoryClient categoryClient,
      TransactionRunner tx,
      Clock clock,
      int maxPerPlace,
      List<String> allowedPrefixes,
      Supplier<UUID> ids,
      int batchSize) {
    this.queue = queue;
    this.categories = categories;
    this.client = client;
    this.categoryClient = categoryClient;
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
    Optional<PhotoCategory> category = categories.claimOne(now);
    if (category.isPresent()) {
      lastRequest = now;
      expand(category.get(), now);
      return true;
    }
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

  private void expand(PhotoCategory category, Instant now) {
    Optional<List<CommonsFileName>> files;
    try {
      files = categoryClient.categoryFiles(category.name(), BATCH);
    } catch (CommonsRateLimitedException e) {
      categories.retry(category.id(), category.attempts(), e.retryAt(now), "RATE_LIMITED " + e.getMessage());
      return;
    } catch (CommonsUnavailableException e) {
      countCategoryFailure(category, now, e.getMessage());
      return;
    }
    if (files.isEmpty()) {
      categories.notFound(category.id());
      return;
    }
    List<CommonsFileName> found = files.get().stream().distinct().limit(BATCH).toList();
    try {
      tx.run(
          () -> {
            found.forEach(
                f -> queue.enqueue(category.placeId(), PhotoCandidateSource.COMMONS_CATEGORY, f, null, now));
            categories.expanded(category.id(), found.size());
          });
    } catch (RuntimeException e) {
      countCategoryFailure(category, now, e.getClass().getSimpleName() + ": " + e.getMessage());
    }
  }

  private void countCategoryFailure(PhotoCategory category, Instant now, String error) {
    int attempts = category.attempts() + 1;
    String message = truncate("ERROR " + (error == null ? "unknown" : error));
    if (attempts >= MAX_ATTEMPTS) {
      categories.fail(category.id(), attempts, message);
    } else {
      categories.retry(category.id(), attempts, now.plus(RETRY_AFTER_ERROR), message);
    }
  }

  private static String truncate(String message) {
    return message.length() > MAX_ERROR ? message.substring(0, MAX_ERROR) : message;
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
    String message = truncate("ERROR " + (error == null ? "unknown" : error));
    if (attempts >= MAX_ATTEMPTS) {
      queue.fail(candidate.id(), attempts, message);
    } else {
      queue.retry(candidate.id(), attempts, now.plus(RETRY_AFTER_ERROR), message);
    }
  }

  private static final CommonsCategoryClient NO_CATEGORY_CLIENT = (category, limit) -> Optional.empty();
}
