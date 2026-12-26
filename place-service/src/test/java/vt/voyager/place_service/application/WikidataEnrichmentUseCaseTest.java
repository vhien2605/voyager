package vt.voyager.place_service.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.application.usecase.WikidataEnrichmentUseCase;
import vt.voyager.place_service.domain.exception.WikidataRateLimitedException;
import vt.voyager.place_service.domain.exception.WikidataUnavailableException;
import vt.voyager.place_service.domain.port.TransactionRunner;
import vt.voyager.place_service.domain.port.WikidataClient;
import vt.voyager.place_service.domain.repository.WikidataEnrichmentRepository;
import vt.voyager.place_service.domain.value.CommonsFileName;
import vt.voyager.place_service.domain.value.DataSource;
import vt.voyager.place_service.domain.value.EnrichmentItem;
import vt.voyager.place_service.domain.value.PhotoCandidateSource;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.WikidataEntity;

/** TC-024 và phần use case của TC-025 (FR-011, ADR-016, RULE-01). */
class WikidataEnrichmentUseCaseTest {
  static final Instant T0 = Instant.parse("2026-12-26T01:00:00Z");
  static final PlaceId A = id("a");
  static final PlaceId SEED_0002 = new PlaceId(UUID.fromString("3f6c1a52-0d1e-4c52-9a51-6b1d2e7a0002"));
  static final PlaceId B = id("b");

  final MutableClock clock = new MutableClock(T0);
  final FakeQueue queue = new FakeQueue();
  final List<Set<String>> calls = new ArrayList<>();
  Function<Set<String>, Map<String, WikidataEntity>> answer = qids -> Map.of();

  final WikidataClient client =
      qids -> {
        calls.add(Set.copyOf(qids));
        return answer.apply(qids);
      };
  final TransactionRunner tx =
      new TransactionRunner() {
        @Override
        public <T> T inTransaction(Supplier<T> work) {
          return work.get();
        }
      };
  final CommonsPhotoResolverUseCaseTest.FakeQueue photos = new CommonsPhotoResolverUseCaseTest.FakeQueue();
  final WikidataEnrichmentUseCase useCase = new WikidataEnrichmentUseCase(queue, photos, client, tx, clock);

  /** TC-007 (place-coverage): mọi giá trị P18 thành Photo Candidate {@code WIKIDATA_P18}. */
  @Test
  void everyP18ImageBecomesAPhotoCandidate() {
    queue.add(new EnrichmentItem(A, "Q10", 0, "Cầu Rồng", true, null));
    var images = List.of(CommonsFileName.parse("A.jpg").orElseThrow(), CommonsFileName.parse("B.jpg").orElseThrow());
    answer = qids -> Map.of("Q10", new WikidataEntity(null, null, images));

    useCase.runOnce();

    assertThat(photos.rows.values())
        .extracting(r -> r.candidate.file().title(), r -> r.candidate.source(), r -> r.candidate.placeId())
        .containsExactlyInAnyOrder(
            org.assertj.core.groups.Tuple.tuple("A.jpg", PhotoCandidateSource.WIKIDATA_P18, A),
            org.assertj.core.groups.Tuple.tuple("B.jpg", PhotoCandidateSource.WIKIDATA_P18, A));
  }

  @Test
  void tc024_fillsDescriptionAndAccentedNameButNeverASeedField() {
    queue.add(new EnrichmentItem(A, "Q10", 0, "Cau Rong", false, DataSource.OSM));
    queue.add(new EnrichmentItem(SEED_0002, "Q1091054", 0, "Chùa Cầu", true, null));
    queue.add(new EnrichmentItem(B, "Q11", 0, "Quán Bé", false, DataSource.OSM));
    answer =
        qids ->
            Map.of(
                "Q10", new WikidataEntity("Cầu Rồng", "cầu ở Đà Nẵng"),
                "Q1091054", new WikidataEntity(null, "x"),
                "Q11", new WikidataEntity("Quán Lớn", null));

    assertThat(useCase.runOnce()).isTrue();

    assertThat(calls).containsExactly(Set.of("Q10", "Q1091054", "Q11"));
    assertThat(queue.descriptions).containsExactly(Map.entry(A, "cầu ở Đà Nẵng"));
    assertThat(queue.names).containsExactly(Map.entry(A, "Cầu Rồng"));
    assertThat(queue.status).containsEntry(A, "DONE").containsEntry(SEED_0002, "DONE").containsEntry(B, "DONE");
  }

  @Test
  void aSeedNameIsNeverReplacedEvenWithoutAccents() {
    queue.add(new EnrichmentItem(A, "Q10", 0, "Hoi An", true, null));
    queue.add(new EnrichmentItem(B, "Q11", 0, "Faifo", true, DataSource.WIKIDATA));
    answer = qids -> Map.of("Q10", new WikidataEntity("Hội An", null), "Q11", new WikidataEntity("Phai Phô", null));

    useCase.runOnce();

    assertThat(queue.names).isEmpty();
    assertThat(queue.status).containsEntry(A, "DONE").containsEntry(B, "DONE");
  }

  @Test
  void anEmptyQueueDoesNotCallWikidata() {
    assertThat(useCase.runOnce()).isFalse();
    assertThat(calls).isEmpty();
  }

  @Test
  void tc025_rateLimitDoesNotCountAnAttemptAndHonoursRetryAfter() {
    queue.add(new EnrichmentItem(A, "Q10", 2, "Cau Rong", false, DataSource.OSM));
    answer =
        qids -> {
          throw new WikidataRateLimitedException(429, Duration.ofSeconds(120), null);
        };

    useCase.runOnce();

    assertThat(queue.attempts).containsEntry(A, 2);
    assertThat(queue.nextAttempt).containsEntry(A, T0.plusSeconds(120));
    assertThat(queue.status).containsEntry(A, "PENDING");
  }

  @Test
  void tc025_retryAfterAsAnHttpDateIsUsedAsIs_andAMissingOneMeansSixtySeconds() {
    Instant at = T0.plusSeconds(300);
    queue.add(new EnrichmentItem(A, "Q10", 0, "Cau Rong", false, DataSource.OSM));
    answer =
        qids -> {
          throw new WikidataRateLimitedException(503, null, at);
        };
    useCase.runOnce();
    assertThat(queue.nextAttempt).containsEntry(A, at);
    assertThat(queue.attempts).containsEntry(A, 0);

    clock.advance(Duration.ofSeconds(301));
    queue.add(new EnrichmentItem(B, "Q11", 0, "Quan Be", false, DataSource.OSM));
    queue.status.put(A, "DONE");
    answer =
        qids -> {
          throw new WikidataRateLimitedException(429, null, null);
        };
    useCase.runOnce();
    assertThat(queue.nextAttempt).containsEntry(B, clock.instant().plusSeconds(60));
  }

  @Test
  void tc025_otherErrorsCountAndTheFifthMakesTheRowFailed() {
    queue.add(new EnrichmentItem(A, "Q10", 0, "Cau Rong", false, DataSource.OSM));
    answer =
        qids -> {
          throw new WikidataUnavailableException("HTTP 500");
        };

    for (int attempt = 1; attempt <= 4; attempt++) {
      useCase.runOnce();
      assertThat(queue.attempts).containsEntry(A, attempt);
      assertThat(queue.status).containsEntry(A, "PENDING");
      assertThat(queue.errors.get(A)).contains("HTTP 500");
      clock.advance(Duration.ofMinutes(30));
    }
    useCase.runOnce();

    assertThat(queue.attempts).containsEntry(A, 5);
    assertThat(queue.status).containsEntry(A, "FAILED");
    assertThat(calls).hasSize(5);
  }

  @Test
  void tc025_batchesHoldAtMostFiftyAndAreAtLeastTwoSecondsApart() {
    for (int i = 0; i < 120; i++) {
      queue.add(new EnrichmentItem(id(Integer.toHexString(i)), "Q" + (100 + i), 0, "Ten " + i, false, DataSource.OSM));
    }

    assertThat(useCase.runOnce()).isTrue();
    clock.advance(Duration.ofMillis(1_999));
    assertThat(useCase.runOnce()).isFalse();
    clock.advance(Duration.ofMillis(1));
    assertThat(useCase.runOnce()).isTrue();
    clock.advance(Duration.ofSeconds(2));
    assertThat(useCase.runOnce()).isTrue();

    assertThat(calls).extracting(Set::size).containsExactly(50, 50, 20);
  }

  @Test
  void oneBrokenPlaceDoesNotStopTheRestOfTheBatch() {
    queue.add(new EnrichmentItem(A, "Q10", 0, "Cau Rong", false, DataSource.OSM));
    queue.add(new EnrichmentItem(B, "Q11", 0, "Quan Be", false, DataSource.OSM));
    queue.failOn = A;
    answer =
        qids -> Map.of("Q10", new WikidataEntity(null, "mô tả A"), "Q11", new WikidataEntity(null, "mô tả B"));

    useCase.runOnce();

    assertThat(queue.descriptions).containsExactly(Map.entry(B, "mô tả B"));
    assertThat(queue.status).containsEntry(A, "PENDING").containsEntry(B, "DONE");
    assertThat(queue.attempts).containsEntry(A, 1);
    assertThat(queue.errors.get(A)).startsWith("IllegalStateException");
  }

  static PlaceId id(String suffix) {
    String hex = ("000000000000" + suffix).substring(suffix.length());
    return new PlaceId(UUID.fromString("7e570000-0000-4000-8000-" + hex));
  }

  static final class MutableClock extends Clock {
    private Instant now;

    MutableClock(Instant now) {
      this.now = now;
    }

    void advance(Duration by) {
      now = now.plus(by);
    }

    @Override
    public Instant instant() {
      return now;
    }

    @Override
    public java.time.ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(java.time.ZoneId zone) {
      return this;
    }
  }

  /** Hàng đợi trong bộ nhớ; ghi lại mọi lệnh để test đọc. */
  static final class FakeQueue implements WikidataEnrichmentRepository {
    final Map<PlaceId, EnrichmentItem> items = new LinkedHashMap<>();
    final Map<PlaceId, String> status = new HashMap<>();
    final Map<PlaceId, Integer> attempts = new HashMap<>();
    final Map<PlaceId, Instant> nextAttempt = new HashMap<>();
    final Map<PlaceId, String> errors = new HashMap<>();
    final Map<PlaceId, String> descriptions = new LinkedHashMap<>();
    final Map<PlaceId, String> names = new LinkedHashMap<>();
    PlaceId failOn;

    void add(EnrichmentItem item) {
      items.put(item.placeId(), item);
      status.put(item.placeId(), "PENDING");
      attempts.put(item.placeId(), item.attempts());
      nextAttempt.put(item.placeId(), Instant.MIN);
    }

    @Override
    public void enqueueIfNeeded(PlaceId id, Instant now) {}

    @Override
    public long countForRun(UUID runId) {
      return 0;
    }

    @Override
    public List<EnrichmentItem> claimBatch(int limit, Instant now) {
      return items.values().stream()
          .filter(i -> status.get(i.placeId()).equals("PENDING"))
          .filter(i -> !nextAttempt.get(i.placeId()).isAfter(now))
          .map(
              i ->
                  new EnrichmentItem(
                      i.placeId(), i.qid(), attempts.get(i.placeId()), i.name(), i.hasDescription(), i.nameSource()))
          .limit(limit)
          .toList();
    }

    @Override
    public void fillDescription(PlaceId id, String description) {
      if (id.equals(failOn)) {
        throw new IllegalStateException("broken place");
      }
      descriptions.put(id, description);
    }

    @Override
    public void rename(PlaceId id, String name) {
      names.put(id, name);
    }

    @Override
    public void markDone(PlaceId id) {
      status.put(id, "DONE");
    }

    @Override
    public void markRetry(PlaceId id, int attempts, Instant nextAttemptAt, String error) {
      this.attempts.put(id, attempts);
      nextAttempt.put(id, nextAttemptAt);
      errors.put(id, error);
    }

    @Override
    public void markFailed(PlaceId id, int attempts, String error) {
      this.attempts.put(id, attempts);
      status.put(id, "FAILED");
      errors.put(id, error);
    }
  }
}
