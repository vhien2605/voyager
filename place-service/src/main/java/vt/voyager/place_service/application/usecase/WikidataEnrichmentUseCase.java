package vt.voyager.place_service.application.usecase;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import vt.voyager.place_service.application.port.inbound.WikidataEnrichmentPort;
import vt.voyager.place_service.domain.exception.WikidataRateLimitedException;
import vt.voyager.place_service.domain.exception.WikidataUnavailableException;
import vt.voyager.place_service.domain.port.TransactionRunner;
import vt.voyager.place_service.domain.port.WikidataClient;
import vt.voyager.place_service.domain.repository.PhotoCandidateRepository;
import vt.voyager.place_service.domain.repository.PhotoCategoryRepository;
import vt.voyager.place_service.domain.repository.WikidataEnrichmentRepository;
import vt.voyager.place_service.domain.value.EnrichmentItem;
import vt.voyager.place_service.domain.value.PhotoCandidateSource;
import vt.voyager.place_service.domain.value.PhotoCategorySource;
import vt.voyager.place_service.domain.value.WikidataEntity;

/**
 * Wikidata Enrichment (FR-011, ADR-016): mỗi lượt gửi tối đa một lô 50 mã Q, hai lô cách nhau ít
 * nhất 2 giây. 429/503 dời lượt theo {@code Retry-After} mà không tính lượt; lỗi khác tính một
 * lượt, tới lượt thứ 5 thì {@code FAILED}. Mỗi Place được ghi trong transaction riêng.
 */
public class WikidataEnrichmentUseCase implements WikidataEnrichmentPort {
  static final int BATCH = 50;
  static final Duration MIN_GAP = Duration.ofSeconds(2);
  static final int MAX_ATTEMPTS = 5;
  static final Duration RETRY_AFTER_ERROR = Duration.ofSeconds(60);
  static final int MAX_ERROR = 1_000;

  private final WikidataEnrichmentRepository queue;
  private final PhotoCandidateRepository photos;
  private final PhotoCategoryRepository categories;
  private final WikidataClient client;
  private final TransactionRunner tx;
  private final Clock clock;
  private Instant lastRequest;

  public WikidataEnrichmentUseCase(
      WikidataEnrichmentRepository queue,
      PhotoCandidateRepository photos,
      WikidataClient client,
      TransactionRunner tx,
      Clock clock) {
    this(queue, photos, NoPhotoCategories.INSTANCE, client, tx, clock);
  }

  public WikidataEnrichmentUseCase(
      WikidataEnrichmentRepository queue,
      PhotoCandidateRepository photos,
      PhotoCategoryRepository categories,
      WikidataClient client,
      TransactionRunner tx,
      Clock clock) {
    this.queue = queue;
    this.photos = photos;
    this.categories = categories;
    this.client = client;
    this.tx = tx;
    this.clock = clock;
  }

  @Override
  public synchronized boolean runOnce() {
    Instant now = clock.instant();
    if (lastRequest != null && now.isBefore(lastRequest.plus(MIN_GAP))) {
      return false;
    }
    List<EnrichmentItem> batch = queue.claimBatch(BATCH, now);
    if (batch.isEmpty()) {
      return false;
    }
    Set<String> qids = new LinkedHashSet<>();
    batch.forEach(item -> qids.add(item.qid()));
    lastRequest = now;
    Map<String, WikidataEntity> found;
    try {
      found = client.fetch(qids);
    } catch (WikidataRateLimitedException e) {
      Instant next = e.retryAt(now);
      batch.forEach(item -> queue.markRetry(item.placeId(), item.attempts(), next, e.getMessage()));
      return true;
    } catch (WikidataUnavailableException e) {
      batch.forEach(item -> countFailure(item, now, e.getMessage()));
      return true;
    }
    for (EnrichmentItem item : batch) {
      try {
        tx.run(() -> apply(item, found.get(item.qid()), now));
      } catch (RuntimeException e) {
        countFailure(item, now, e.getClass().getSimpleName() + ": " + e.getMessage());
      }
    }
    return true;
  }

  /** RULE-01: chỉ điền mô tả còn trống, chỉ đổi tên OSM chưa có dấu; trường seed không đổi. */
  private void apply(EnrichmentItem item, WikidataEntity entity, Instant now) {
    if (entity != null) {
      // place-coverage FR-004: mọi P18 thành Photo Candidate; cặp đã có thì bỏ qua.
      entity.imageFiles()
          .forEach(file -> photos.enqueue(item.placeId(), PhotoCandidateSource.WIKIDATA_P18, file, null, now));
      // ADR-024: P373 thành Photo Category; cặp đã có thì bỏ qua.
      if (entity.commonsCategory() != null) {
        categories.enqueue(item.placeId(), PhotoCategorySource.WIKIDATA_P373, entity.commonsCategory(), now);
      }
      if (!item.hasDescription() && entity.descriptionVi() != null) {
        queue.fillDescription(item.placeId(), entity.descriptionVi());
      }
      if (item.nameMayBeReplaced() && entity.labelVi() != null) {
        queue.rename(item.placeId(), entity.labelVi());
      }
    }
    queue.markDone(item.placeId());
  }

  private void countFailure(EnrichmentItem item, Instant now, String error) {
    int attempts = item.attempts() + 1;
    String message = error == null ? "unknown" : error;
    if (message.length() > MAX_ERROR) {
      message = message.substring(0, MAX_ERROR);
    }
    if (attempts >= MAX_ATTEMPTS) {
      queue.markFailed(item.placeId(), attempts, message);
    } else {
      queue.markRetry(item.placeId(), attempts, now.plus(RETRY_AFTER_ERROR), message);
    }
  }
}
