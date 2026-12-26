package vt.voyager.place_service.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.application.usecase.CommonsPhotoResolverUseCase;
import vt.voyager.place_service.domain.exception.CommonsRateLimitedException;
import vt.voyager.place_service.domain.exception.CommonsUnavailableException;
import vt.voyager.place_service.domain.port.CommonsCategoryClient;
import vt.voyager.place_service.domain.port.CommonsClient;
import vt.voyager.place_service.domain.port.TransactionRunner;
import vt.voyager.place_service.domain.repository.PhotoCandidateRepository;
import vt.voyager.place_service.domain.repository.PhotoCategoryRepository;
import vt.voyager.place_service.domain.value.CommonsCategoryName;
import vt.voyager.place_service.domain.value.CommonsFile;
import vt.voyager.place_service.domain.value.CommonsFileName;
import vt.voyager.place_service.domain.value.ExistingPhoto;
import vt.voyager.place_service.domain.value.NewPhoto;
import vt.voyager.place_service.domain.value.PhotoCandidate;
import vt.voyager.place_service.domain.value.PhotoCandidateSource;
import vt.voyager.place_service.domain.value.PhotoCategory;
import vt.voyager.place_service.domain.value.PhotoCategorySource;
import vt.voyager.place_service.domain.value.PhotoCategoryStatus;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.RejectReason;

/** TC-008 (place-coverage): lô, lỗi, giãn nhịp của CommonsPhotoResolver (FR-005, FR-010, RULE-18, RULE-19). */
class CommonsPhotoResolverUseCaseTest {
  static final Instant T0 = Instant.parse("2026-12-26T01:00:00Z");
  static final List<String> PREFIXES =
      List.of("https://commons.wikimedia.org/", "https://upload.wikimedia.org/");

  final MutableClock clock = new MutableClock(T0);
  final FakeQueue queue = new FakeQueue();
  final List<Set<CommonsFileName>> calls = new ArrayList<>();
  Function<Set<CommonsFileName>, Map<CommonsFileName, CommonsFile>> answer = CommonsPhotoResolverUseCaseTest::allGood;

  final CommonsClient client =
      new CommonsClient() {
        @Override
        public Map<CommonsFileName, CommonsFile> fetch(Set<CommonsFileName> files) {
          calls.add(Set.copyOf(files));
          return answer.apply(files);
        }
      };
  final TransactionRunner tx =
      new TransactionRunner() {
        @Override
        public <T> T inTransaction(Supplier<T> work) {
          return work.get();
        }
      };
  final CommonsPhotoResolverUseCase useCase =
      new CommonsPhotoResolverUseCase(queue, client, tx, clock, 20, PREFIXES, UUID::randomUUID);

  // ---- category (TC-018) ----
  final FakeCategories categories = new FakeCategories();
  final List<String> categoryCalls = new ArrayList<>();
  Function<CommonsCategoryName, Optional<List<CommonsFileName>>> members =
      c -> Optional.of(List.of(name("c1.jpg"), name("c2.jpg"), name("c3.jpg")));
  final CommonsCategoryClient categoryClient =
      (category, limit) -> {
        categoryCalls.add(category.title() + ":" + limit);
        return members.apply(category);
      };
  final CommonsPhotoResolverUseCase withCategories =
      new CommonsPhotoResolverUseCase(
          queue, categories, client, categoryClient, tx, clock, 20, PREFIXES, UUID::randomUUID, 50);

  @Test
  void aDueCategoryIsTheOnlyRequestOfItsRound_andItsFilesResolveNext() {
    categories.add(place("d7"), "Hai Van Pass");
    add("d8", PhotoCandidateSource.OSM_TAG, "other.jpg");

    assertThat(withCategories.runOnce()).isTrue();

    assertThat(categoryCalls).containsExactly("Hai Van Pass:50");
    assertThat(calls).isEmpty();
    assertThat(categories.only().status).isEqualTo(PhotoCategoryStatus.EXPANDED);
    assertThat(categories.only().filesFound).isEqualTo(3);
    assertThat(queue.rows.values())
        .filteredOn(r -> r.candidate.source() == PhotoCandidateSource.COMMONS_CATEGORY)
        .extracting(r -> r.candidate.file().title())
        .containsExactlyInAnyOrder("c1.jpg", "c2.jpg", "c3.jpg");

    clock.advance(Duration.ofSeconds(2));
    withCategories.runOnce();
    assertThat(calls).singleElement().satisfies(batch -> assertThat(batch).hasSize(4));
    assertThat(categoryCalls).hasSize(1);
  }

  @Test
  void atMostFiftyFilesAndExistingPairsAreSkipped() {
    categories.add(place("d7"), "Big");
    var sixty = new ArrayList<CommonsFileName>();
    for (int i = 0; i < 60; i++) sixty.add(name("f" + i + ".jpg"));
    members = c -> Optional.of(sixty);
    withCategories.runOnce();
    assertThat(queue.rows).hasSize(50);

    categories.add(place("d9"), "Small");
    queue.enqueue(place("d9"), PhotoCandidateSource.WIKIDATA_P18, name("c1.jpg"), null, clock.instant());
    members = c -> Optional.of(List.of(name("c1.jpg"), name("c2.jpg"), name("c3.jpg")));
    clock.advance(Duration.ofSeconds(2));
    withCategories.runOnce();
    assertThat(queue.rows.values()).filteredOn(r -> r.candidate.placeId().equals(place("d9"))).hasSize(3);
    assertThat(categories.rows.get(1).filesFound).isEqualTo(3);
  }

  @Test
  void aMissingCategoryIsNotFound() {
    categories.add(place("d7"), "Nowhere");
    members = c -> Optional.empty();
    withCategories.runOnce();
    assertThat(categories.only().status).isEqualTo(PhotoCategoryStatus.NOT_FOUND);
    assertThat(queue.rows).isEmpty();
  }

  @Test
  void categoryErrorsFollowRule18And19() {
    categories.add(place("d7"), "Hai Van Pass");
    members = c -> { throw new CommonsRateLimitedException(429, Duration.ofSeconds(30), null); };
    withCategories.runOnce();
    assertThat(categories.only().status).isEqualTo(PhotoCategoryStatus.PENDING);
    assertThat(categories.only().attempts).isZero();
    assertThat(categories.only().next).isEqualTo(T0.plusSeconds(30));

    members = c -> { throw new CommonsUnavailableException("HTTP 500"); };
    for (int i = 0; i < 5; i++) {
      clock.advance(Duration.ofSeconds(61));
      withCategories.runOnce();
    }
    assertThat(categories.only().status).isEqualTo(PhotoCategoryStatus.FAILED);
    assertThat(categories.only().attempts).isEqualTo(5);
  }

  static final class CategoryRow {
    final PhotoCategory category;
    PhotoCategoryStatus status = PhotoCategoryStatus.PENDING;
    int attempts;
    Instant next = T0;
    Integer filesFound;

    CategoryRow(PhotoCategory category) {
      this.category = category;
    }
  }

  static final class FakeCategories implements PhotoCategoryRepository {
    final List<CategoryRow> rows = new ArrayList<>();

    void add(PlaceId place, String title) {
      enqueue(place, PhotoCategorySource.WIKIDATA_P373, CommonsCategoryName.parse(title).orElseThrow(), T0);
    }

    CategoryRow only() {
      assertThat(rows).hasSize(1);
      return rows.getFirst();
    }

    CategoryRow row(UUID id) {
      return rows.stream().filter(r -> r.category.id().equals(id)).findFirst().orElseThrow();
    }

    @Override
    public boolean enqueue(PlaceId place, PhotoCategorySource source, CommonsCategoryName name, Instant now) {
      rows.add(new CategoryRow(new PhotoCategory(UUID.randomUUID(), place, name, 0)));
      return true;
    }

    @Override
    public Optional<PhotoCategory> claimOne(Instant now) {
      return rows.stream()
          .filter(r -> r.status == PhotoCategoryStatus.PENDING && !r.next.isAfter(now))
          .findFirst()
          .map(r -> new PhotoCategory(r.category.id(), r.category.placeId(), r.category.name(), r.attempts));
    }

    @Override
    public void expanded(UUID id, int filesFound) {
      row(id).status = PhotoCategoryStatus.EXPANDED;
      row(id).filesFound = filesFound;
    }

    @Override
    public void notFound(UUID id) {
      row(id).status = PhotoCategoryStatus.NOT_FOUND;
    }

    @Override
    public void retry(UUID id, int attempts, Instant next, String error) {
      row(id).attempts = attempts;
      row(id).next = next;
    }

    @Override
    public void fail(UUID id, int attempts, String error) {
      row(id).status = PhotoCategoryStatus.FAILED;
      row(id).attempts = attempts;
    }
  }

  static CommonsFileName name(String title) {
    return CommonsFileName.parse(title).orElseThrow();
  }

  static CommonsFile good(CommonsFileName name) {
    String slug = name.title().replace(' ', '_');
    return new CommonsFile(
        name.title(),
        "https://commons.wikimedia.org/wiki/File:" + slug,
        "https://upload.wikimedia.org/wikipedia/commons/a/ab/" + slug,
        "https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/" + slug + "/500px-" + slug,
        4000,
        "image/jpeg",
        "cc-by-4.0",
        false,
        "Tác giả");
  }

  static Map<CommonsFileName, CommonsFile> allGood(Set<CommonsFileName> files) {
    Map<CommonsFileName, CommonsFile> found = new HashMap<>();
    files.forEach(f -> found.put(f, good(f)));
    return found;
  }

  PlaceId place(String tail) {
    return new PlaceId(UUID.fromString("7e570000-0000-4000-8000-0000000000" + tail));
  }

  void add(String tail, PhotoCandidateSource source, String file) {
    queue.enqueue(place(tail), source, name(file), source == PhotoCandidateSource.CURATED ? 0 : null, clock.instant());
  }

  @Test
  void resolvesABatchWithOneRequest() {
    add("a1", PhotoCandidateSource.OSM_TAG, "a.jpg");
    add("a2", PhotoCandidateSource.OSM_TAG, "b.jpg");
    add("a3", PhotoCandidateSource.OSM_TAG, "c.jpg");

    assertThat(useCase.runOnce()).isTrue();

    assertThat(calls).hasSize(1);
    assertThat(calls.getFirst()).extracting(CommonsFileName::title).containsExactlyInAnyOrder("a.jpg", "b.jpg", "c.jpg");
    assertThat(queue.rows.values()).allSatisfy(r -> assertThat(r.status).isEqualTo("RESOLVED"));
    assertThat(queue.photos.values()).hasSize(3).allSatisfy(list -> assertThat(list).hasSize(1));
    assertThat(queue.photos.get(place("a1")).getFirst().author()).isEqualTo("Tác giả");
  }

  @Test
  void batchesAreAtMostFiftyAndTwoSecondsApart() {
    for (int i = 0; i < 60; i++) {
      add("%02d".formatted(i), PhotoCandidateSource.OSM_TAG, "f" + i + ".jpg");
    }
    useCase.runOnce();
    assertThat(calls.getFirst()).hasSize(50);

    clock.advance(Duration.ofMillis(1_900));
    assertThat(useCase.runOnce()).isFalse();
    assertThat(calls).hasSize(1);

    clock.advance(Duration.ofMillis(100));
    assertThat(useCase.runOnce()).isTrue();
    assertThat(calls.get(1)).hasSize(10);
  }

  @Test
  void ordersCuratedThenP18ThenOsmTag() {
    add("b1", PhotoCandidateSource.OSM_TAG, "old.jpg");
    clock.advance(Duration.ofSeconds(1));
    add("b2", PhotoCandidateSource.WIKIDATA_P18, "p18.jpg");
    add("b3", PhotoCandidateSource.CURATED, "curated.jpg");
    var small = new CommonsPhotoResolverUseCase(queue, client, tx, clock, 20, PREFIXES, UUID::randomUUID, 2);

    small.runOnce();

    assertThat(calls.getFirst()).extracting(CommonsFileName::title).containsExactlyInAnyOrder("curated.jpg", "p18.jpg");
  }

  @Test
  void missingFilesAreNotFound() {
    add("c1", PhotoCandidateSource.OSM_TAG, "gone.jpg");
    answer = files -> Map.of();
    useCase.runOnce();
    assertThat(queue.only().status).isEqualTo("REJECTED");
    assertThat(queue.only().reason).isEqualTo(RejectReason.NOT_FOUND);
  }

  @Test
  void rateLimitPostponesTheWholeBatchWithoutCountingAnAttempt() {
    add("d1", PhotoCandidateSource.OSM_TAG, "a.jpg");
    add("d2", PhotoCandidateSource.OSM_TAG, "b.jpg");
    answer = files -> { throw new CommonsRateLimitedException(429, Duration.ofSeconds(120), null); };

    useCase.runOnce();

    assertThat(queue.rows.values()).allSatisfy(r -> {
      assertThat(r.status).isEqualTo("PENDING");
      assertThat(r.attempts).isZero();
      assertThat(r.nextAt).isEqualTo(T0.plusSeconds(120));
    });
    answer = CommonsPhotoResolverUseCaseTest::allGood;
    clock.advance(Duration.ofSeconds(119));
    useCase.runOnce();
    assertThat(calls).hasSize(1);
    clock.advance(Duration.ofSeconds(1));
    useCase.runOnce();
    assertThat(calls).hasSize(2);
  }

  @Test
  void retryAfterDefaultsToSixtySecondsAndAcceptsAnHttpDate() {
    add("e1", PhotoCandidateSource.OSM_TAG, "a.jpg");
    answer = files -> { throw new CommonsRateLimitedException(503, null, null); };
    useCase.runOnce();
    assertThat(queue.only().nextAt).isEqualTo(T0.plusSeconds(60));

    clock.advance(Duration.ofSeconds(60));
    Instant at = clock.instant().plusSeconds(300);
    answer = files -> { throw new CommonsRateLimitedException(429, null, at); };
    useCase.runOnce();
    assertThat(queue.only().nextAt).isEqualTo(at);
  }

  @Test
  void otherErrorsFailAfterFiveAttempts() {
    add("f1", PhotoCandidateSource.OSM_TAG, "a.jpg");
    answer = files -> { throw new CommonsUnavailableException("HTTP 500"); };
    for (int i = 1; i <= 4; i++) {
      useCase.runOnce();
      assertThat(queue.only().status).isEqualTo("PENDING");
      assertThat(queue.only().attempts).isEqualTo(i);
      assertThat(queue.only().nextAt).isEqualTo(clock.instant().plusSeconds(60));
      clock.advance(Duration.ofSeconds(60));
    }
    useCase.runOnce();
    assertThat(queue.only().status).isEqualTo("FAILED");
    assertThat(queue.only().error).startsWith("ERROR");
  }

  @Test
  void nothingDueSendsNoRequest() {
    assertThat(useCase.runOnce()).isFalse();
    assertThat(calls).isEmpty();
    assertThat(queue.curatedCalls).isEqualTo(1);
  }

  @Test
  void twoCandidatesOfOnePlaceGetConsecutivePositions() {
    add("e9", PhotoCandidateSource.OSM_TAG, "a.jpg");
    add("e9", PhotoCandidateSource.WIKIDATA_P18, "b.jpg");
    useCase.runOnce();
    assertThat(queue.photos.get(place("e9"))).extracting(NewPhoto::position).containsExactlyInAnyOrder(10, 11);
  }

  // ---- fakes ----

  static final class Row {
    final PhotoCandidate candidate;
    final Instant createdAt;
    String status = "PENDING";
    RejectReason reason;
    int attempts;
    Instant nextAt;
    String error;

    Row(PhotoCandidate candidate, Instant createdAt) {
      this.candidate = candidate;
      this.createdAt = createdAt;
      this.nextAt = createdAt;
    }
  }

  static final class FakeQueue implements PhotoCandidateRepository {
    final Map<UUID, Row> rows = new LinkedHashMap<>();
    final Map<PlaceId, List<NewPhoto>> photos = new HashMap<>();

    Row only() {
      assertThat(rows).hasSize(1);
      return rows.values().iterator().next();
    }

    @Override
    public boolean enqueue(PlaceId place, PhotoCandidateSource source, CommonsFileName file, Integer hint, Instant now) {
      boolean exists = rows.values().stream()
          .anyMatch(r -> r.candidate.placeId().equals(place) && r.candidate.file().equals(file));
      if (exists) return false;
      var c = new PhotoCandidate(UUID.randomUUID(), place, source, file, hint, 0);
      rows.put(c.id(), new Row(c, now));
      return true;
    }

    int curatedCalls;

    @Override
    public int enqueueCurated(Instant now) {
      curatedCalls++;
      return 0;
    }

    @Override
    public List<PhotoCandidate> claimBatch(int limit, Instant now) {
      return rows.values().stream()
          .filter(r -> r.status.equals("PENDING") && !r.nextAt.isAfter(now))
          .sorted(Comparator.<Row>comparingInt(r -> r.candidate.source().ordinal()).thenComparing(r -> r.createdAt))
          .limit(limit)
          .map(r -> new PhotoCandidate(r.candidate.id(), r.candidate.placeId(), r.candidate.source(),
              r.candidate.file(), r.candidate.positionHint(), r.attempts))
          .toList();
    }

    @Override
    public List<ExistingPhoto> existingPhotos(PlaceId place) {
      return photos.getOrDefault(place, List.of()).stream()
          .map(p -> new ExistingPhoto(p.position(), p.sourcePageUrl(), false))
          .toList();
    }

    @Override
    public void resolve(UUID candidate, PlaceId place, UUID photoId, NewPhoto photo) {
      photos.computeIfAbsent(place, k -> new ArrayList<>()).add(photo);
      rows.get(candidate).status = "RESOLVED";
    }

    @Override
    public void reject(UUID candidate, RejectReason reason) {
      rows.get(candidate).status = "REJECTED";
      rows.get(candidate).reason = reason;
    }

    @Override
    public void retry(UUID candidate, int attempts, Instant nextAttemptAt, String error) {
      Row r = rows.get(candidate);
      r.attempts = attempts;
      r.nextAt = nextAttemptAt;
      r.error = error;
    }

    @Override
    public void fail(UUID candidate, int attempts, String error) {
      Row r = rows.get(candidate);
      r.status = "FAILED";
      r.attempts = attempts;
      r.error = error;
    }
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
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }
  }
}
