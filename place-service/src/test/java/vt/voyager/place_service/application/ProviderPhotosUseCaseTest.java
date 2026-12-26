package vt.voyager.place_service.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.application.dto.ProviderPhotoResult;
import vt.voyager.place_service.application.usecase.ProviderPhotosUseCase;
import vt.voyager.place_service.domain.aggregate.Place;
import vt.voyager.place_service.domain.criteria.PlaceSearchCriteria;
import vt.voyager.place_service.domain.exception.PlaceNotFoundException;
import vt.voyager.place_service.domain.exception.ProviderPhotoUnavailableException;
import vt.voyager.place_service.domain.port.ProviderPhotoQuota;
import vt.voyager.place_service.domain.port.ProviderPhotoSource;
import vt.voyager.place_service.domain.repository.PlaceRepository;
import vt.voyager.place_service.domain.value.Region;
import vt.voyager.place_service.domain.value.OpeningHours;
import vt.voyager.place_service.domain.value.PlaceCategory;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.PlacePage;
import vt.voyager.place_service.domain.value.PlacePhoto;
import vt.voyager.place_service.domain.value.ProviderPhoto;
import vt.voyager.place_service.domain.value.ProviderReference;

/** TC-022: các đường xử lý của ảnh provider, với nguồn và quota giả. */
class ProviderPhotosUseCaseTest {
  static final PlaceId ID = new PlaceId(UUID.fromString("7e570000-0000-4000-8000-0000000000c1"));
  static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-25T03:00:00Z"), ZoneOffset.UTC);

  final FakeSource source = new FakeSource();
  final FakeQuota quota = new FakeQuota();
  final RecordingLogger log = new RecordingLogger();
  Place place = place(List.of());

  final ProviderPhotosUseCase useCase =
      new ProviderPhotosUseCase(
          new OnePlace(), source, quota, CLOCK, log, Duration.ofSeconds(2));

  @Test
  void eligiblePlaceGetsTheFirstThreePhotosInSourceOrder() {
    source.answer = () -> IntStream.rangeClosed(1, 5).mapToObj(ProviderPhotosUseCaseTest::photo).toList();

    var photos = useCase.providerPhotos(ID);

    assertThat(photos).extracting(ProviderPhotoResult::url).containsExactly("u1", "u2", "u3");
    assertThat(photos.getFirst().attributions())
        .containsExactly(new ProviderPhotoResult.Attribution("Tác giả 1", "https://maps/1"));
    assertThat(photos.getFirst().widthPx()).isEqualTo(101);
    assertThat(source.calls).containsExactly("ChIJ-c1:3");
    assertThat(quota.reservations).containsExactly(YearMonth.of(2026, 12) + ":4");
  }

  @Test
  void placeWithStoredCcPhotoNeverTouchesSourceOrQuota() {
    place =
        place(
            List.of(
                new PlacePhoto(
                    UUID.randomUUID(), 0, "WIKIMEDIA_COMMONS", "https://c/x", "A", "CC-BY-4.0",
                    "https://cc/", "t", "d")));

    assertThat(useCase.providerPhotos(ID)).isEmpty();
    assertThat(source.calls).isEmpty();
    assertThat(quota.reservations).isEmpty();
  }

  @Test
  void failingSourceGivesNoPhotos() {
    source.answer =
        () -> {
          throw new ProviderPhotoUnavailableException("403");
        };
    assertThat(useCase.providerPhotos(ID)).isEmpty();

    source.answer =
        () -> {
          throw new IllegalStateException("lỗi lạ");
        };
    assertThat(useCase.providerPhotos(ID)).isEmpty();
  }

  @Test
  void hangingSourceIsCutOffWithinThreeSeconds() {
    source.answer =
        () -> {
          try {
            Thread.sleep(5000);
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
          return List.of(photo(1));
        };
    long start = System.nanoTime();

    assertThat(useCase.providerPhotos(ID)).isEmpty();
    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThanOrEqualTo(Duration.ofSeconds(3));
  }

  @Test
  void exhaustedQuotaSkipsTheSourceAndWarnsOncePerMonth() {
    quota.allow = false;

    for (int i = 0; i < 3; i++) {
      assertThat(useCase.providerPhotos(ID)).isEmpty();
    }

    assertThat(source.calls).isEmpty();
    assertThat(log.warnings).hasSize(1);
  }

  @Test
  void emptySourceGivesNoPhotos() {
    source.answer = List::of;
    assertThat(useCase.providerPhotos(ID)).isEmpty();
  }

  @Test
  void disabledSourceGivesNoPhotosWithoutQuota() {
    source.enabled = false;
    assertThat(useCase.providerPhotos(ID)).isEmpty();
    assertThat(quota.reservations).isEmpty();
  }

  @Test
  void unknownPlaceIsNotFound() {
    place = null;
    assertThatThrownBy(() -> useCase.providerPhotos(ID)).isInstanceOf(PlaceNotFoundException.class);
  }

  static Place place(List<PlacePhoto> photos) {
    return new Place(
        ID, "Quán thử", "Mô tả", new Region("DA_NANG", "Thành phố Đà Nẵng", null, null), List.of(PlaceCategory.CAFE), "Địa chỉ", null, null,
        null, new OpeningHours(List.of()), LocalDate.of(2026, 12, 25), photos,
        List.of(new ProviderReference("GOOGLE", "ChIJ-c1")),
        null,
        List.of());
  }

  static ProviderPhoto photo(int n) {
    return new ProviderPhoto(
        "u" + n, 100 + n, 50 + n, List.of(new ProviderPhoto.Attribution("Tác giả " + n, "https://maps/" + n)));
  }

  class OnePlace implements PlaceRepository {
    @Override
    public Optional<Place> findById(PlaceId id) {
      return Optional.ofNullable(place);
    }

    @Override
    public PlacePage search(PlaceSearchCriteria criteria, LocalDateTime openAt) {
      throw new UnsupportedOperationException();
    }
  }

  static class FakeSource implements ProviderPhotoSource {
    final List<String> calls = new CopyOnWriteArrayList<>();
    volatile Supplier<List<ProviderPhoto>> answer = List::of;
    volatile boolean enabled = true;

    @Override
    public List<ProviderPhoto> fetch(String externalId, int max) {
      calls.add(externalId + ":" + max);
      return answer.get();
    }

    @Override
    public boolean enabled() {
      return enabled;
    }
  }

  static class FakeQuota implements ProviderPhotoQuota {
    final List<String> reservations = new CopyOnWriteArrayList<>();
    volatile boolean allow = true;

    @Override
    public boolean tryReserve(YearMonth month, int calls) {
      if (allow) {
        reservations.add(month + ":" + calls);
      }
      return allow;
    }
  }

  static class RecordingLogger implements System.Logger {
    final List<String> warnings = new CopyOnWriteArrayList<>();
    final AtomicInteger other = new AtomicInteger();

    @Override
    public String getName() {
      return "test";
    }

    @Override
    public boolean isLoggable(Level level) {
      return true;
    }

    @Override
    public void log(Level level, ResourceBundle bundle, String msg, Throwable thrown) {
      record(level, msg);
    }

    @Override
    public void log(Level level, ResourceBundle bundle, String format, Object... params) {
      record(level, format);
    }

    private void record(Level level, String msg) {
      if (level == Level.WARNING) {
        warnings.add(msg);
      } else {
        other.incrementAndGet();
      }
    }
  }
}
