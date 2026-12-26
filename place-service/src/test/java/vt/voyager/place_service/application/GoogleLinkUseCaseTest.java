package vt.voyager.place_service.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.application.usecase.GoogleLinkUseCase;
import vt.voyager.place_service.domain.exception.GoogleRateLimitedException;
import vt.voyager.place_service.domain.exception.GoogleUnavailableException;
import vt.voyager.place_service.domain.port.GooglePlaceSearch;
import vt.voyager.place_service.domain.port.TransactionRunner;
import vt.voyager.place_service.domain.repository.GoogleLinkRepository;
import vt.voyager.place_service.domain.value.Coordinates;
import vt.voyager.place_service.domain.value.GoogleLinkItem;
import vt.voyager.place_service.domain.value.GoogleLinkStatus;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.SearchArea;

/** TC-011 (place-coverage): Google Link theo từng phản hồi của Google giả. */
class GoogleLinkUseCaseTest {
  static final Instant T0 = Instant.parse("2026-12-26T01:00:00Z");
  static final PlaceId CAFE_A = id("a1");
  static final PlaceId OTHER = id("a2");

  final CommonsPhotoResolverUseCaseTest.MutableClock clock = new CommonsPhotoResolverUseCaseTest.MutableClock(T0);
  final FakeLinks links = new FakeLinks();
  final List<String> queries = new ArrayList<>();
  final List<SearchArea> areas = new ArrayList<>();
  final List<Instant> requestTimes = new ArrayList<>();
  Supplier<List<String>> answer = () -> List.of("ChIJ1");

  final GooglePlaceSearch search =
      (text, area, pageSize) -> {
        queries.add(text + ":" + pageSize);
        areas.add(area);
        requestTimes.add(clock.instant());
        return answer.get();
      };
  final TransactionRunner tx =
      new TransactionRunner() {
        @Override
        public <T> T inTransaction(Supplier<T> work) {
          return work.get();
        }
      };

  GoogleLinkUseCase useCase(boolean enabled) {
    return new GoogleLinkUseCase(links, search, tx, clock, enabled, clock::advance);
  }

  static PlaceId id(String tail) {
    return new PlaceId(UUID.fromString("7e570000-0000-4000-8000-0000000000" + tail));
  }

  @Test
  void withoutAKeyNothingIsSent() {
    links.add(CAFE_A, "Cafe A");
    assertThat(useCase(false).runOnce()).isFalse();
    assertThat(queries).isEmpty();
    assertThat(links.status(CAFE_A)).isEqualTo(GoogleLinkStatus.PENDING);
  }

  @Test
  void exactlyOneResultLinksThePlace() {
    links.add(CAFE_A, "Cafe A");
    assertThat(useCase(true).runOnce()).isTrue();
    assertThat(links.status(CAFE_A)).isEqualTo(GoogleLinkStatus.LINKED);
    assertThat(links.refs).containsEntry("ChIJ1", CAFE_A);
    assertThat(queries).containsExactly("Cafe A:2");
    SearchArea area = areas.getFirst();
    assertThat(area.lowLatitude()).isCloseTo(15.9985, org.assertj.core.data.Offset.offset(1e-9));
    assertThat(area.highLatitude()).isCloseTo(16.0015, org.assertj.core.data.Offset.offset(1e-9));
    assertThat(area.lowLongitude()).isCloseTo(107.99844, org.assertj.core.data.Offset.offset(1e-5));
    assertThat(area.highLongitude()).isCloseTo(108.00156, org.assertj.core.data.Offset.offset(1e-5));
  }

  @Test
  void zeroOrTwoResultsAreNoMatchOrAmbiguous() {
    links.add(CAFE_A, "Cafe A");
    answer = List::of;
    useCase(true).runOnce();
    assertThat(links.status(CAFE_A)).isEqualTo(GoogleLinkStatus.NO_MATCH);

    links.add(OTHER, "Cafe B");
    answer = () -> List.of("ChIJ1", "ChIJ2");
    clock.advance(Duration.ofSeconds(2));
    useCase(true).runOnce();
    assertThat(links.status(OTHER)).isEqualTo(GoogleLinkStatus.AMBIGUOUS);
    assertThat(links.refs).isEmpty();
  }

  @Test
  void anIdOwnedByAnotherPlaceIsAConflict() {
    links.refs.put("ChIJ1", OTHER);
    links.add(CAFE_A, "Cafe A");
    useCase(true).runOnce();
    assertThat(links.status(CAFE_A)).isEqualTo(GoogleLinkStatus.CONFLICT);
    assertThat(links.refs).containsOnly(Map.entry("ChIJ1", OTHER));
  }

  @Test
  void rateLimitKeepsTheAttemptAndWaits() {
    links.add(CAFE_A, "Cafe A");
    answer = () -> { throw new GoogleRateLimitedException(429, Duration.ofSeconds(30), null); };
    useCase(true).runOnce();
    var row = links.rows.get(CAFE_A);
    assertThat(row.status).isEqualTo(GoogleLinkStatus.PENDING);
    assertThat(row.attempts).isZero();
    assertThat(row.next).isEqualTo(T0.plusSeconds(30));
  }

  @Test
  void fiveErrorsFail() {
    links.add(CAFE_A, "Cafe A");
    answer = () -> { throw new GoogleUnavailableException("HTTP 500"); };
    var useCase = useCase(true);
    for (int i = 0; i < 5; i++) {
      useCase.runOnce();
      clock.advance(Duration.ofSeconds(61));
    }
    assertThat(links.rows.get(CAFE_A).status).isEqualTo(GoogleLinkStatus.FAILED);
    assertThat(links.rows.get(CAFE_A).attempts).isEqualTo(5);
  }

  @Test
  void batchesOfTenWithOneSecondBetweenRequests() {
    for (int i = 10; i < 22; i++) links.add(id(String.valueOf(i)), "Place " + i);
    answer = List::of;
    useCase(true).runOnce();
    assertThat(queries).hasSize(10);
    for (int i = 1; i < requestTimes.size(); i++) {
      assertThat(Duration.between(requestTimes.get(i - 1), requestTimes.get(i))).isGreaterThanOrEqualTo(Duration.ofSeconds(1));
    }
  }

  @Test
  void aBlankNameFailsWithoutARequest() {
    links.add(CAFE_A, "   ");
    useCase(true).runOnce();
    assertThat(queries).isEmpty();
    assertThat(links.status(CAFE_A)).isEqualTo(GoogleLinkStatus.FAILED);
  }

  // ---- fake ----

  static final class Row {
    final GoogleLinkItem item;
    GoogleLinkStatus status = GoogleLinkStatus.PENDING;
    int attempts;
    Instant next = T0;

    Row(GoogleLinkItem item) {
      this.item = item;
    }
  }

  static final class FakeLinks implements GoogleLinkRepository {
    final Map<PlaceId, Row> rows = new LinkedHashMap<>();
    final Map<String, PlaceId> refs = new HashMap<>();

    void add(PlaceId id, String name) {
      rows.put(id, new Row(new GoogleLinkItem(id, name, new Coordinates(16.0, 108.0), 0)));
    }

    GoogleLinkStatus status(PlaceId id) {
      return rows.get(id).status;
    }

    @Override
    public void enqueue(PlaceId place, Instant now) {}

    @Override
    public List<GoogleLinkItem> claimBatch(int limit, Instant now) {
      return rows.values().stream()
          .filter(r -> r.status == GoogleLinkStatus.PENDING && !r.next.isAfter(now))
          .limit(limit)
          .map(r -> new GoogleLinkItem(r.item.placeId(), r.item.name(), r.item.coordinates(), r.attempts))
          .toList();
    }

    @Override
    public Optional<PlaceId> ownerOf(String googlePlaceId) {
      return Optional.ofNullable(refs.get(googlePlaceId));
    }

    @Override
    public boolean link(PlaceId place, String googlePlaceId) {
      refs.put(googlePlaceId, place);
      rows.get(place).status = GoogleLinkStatus.LINKED;
      return true;
    }

    @Override
    public void mark(PlaceId place, GoogleLinkStatus status) {
      rows.get(place).status = status;
    }

    @Override
    public void retry(PlaceId place, int attempts, Instant next, String error) {
      rows.get(place).attempts = attempts;
      rows.get(place).next = next;
    }

    @Override
    public void fail(PlaceId place, int attempts, String error) {
      rows.get(place).status = GoogleLinkStatus.FAILED;
      rows.get(place).attempts = attempts;
    }
  }
}
