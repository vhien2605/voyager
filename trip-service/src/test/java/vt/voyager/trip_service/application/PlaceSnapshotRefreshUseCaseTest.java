package vt.voyager.trip_service.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import vt.voyager.trip_service.application.dto.RefreshResult;
import vt.voyager.trip_service.application.usecase.PlaceSnapshotRefreshUseCase;
import vt.voyager.trip_service.domain.exception.DependencyUnavailableException;
import vt.voyager.trip_service.domain.port.TransactionRunner;
import vt.voyager.trip_service.domain.repository.PlaceSnapshotRepository;
import vt.voyager.trip_service.domain.value.PlaceSnapshot;

/** TC-016 (FR-016): job làm mới chọn tối đa 50 Place cũ hơn 24 giờ và xử lý từng kết quả. */
class PlaceSnapshotRefreshUseCaseTest {
  private static final Instant NOW = Instant.parse("2027-02-01T03:00:00Z");
  private static final TransactionRunner TX =
      new TransactionRunner() {
        @Override
        public <T> T inTransaction(Supplier<T> work) {
          return work.get();
        }
      };

  private final UUID renamed = UUID.randomUUID();
  private final UUID removed = UUID.randomUUID();
  private final UUID broken = UUID.randomUUID();
  private final List<String> calls = new ArrayList<>();
  private Instant askedBefore;
  private int askedLimit;

  private final PlaceSnapshotRepository store =
      new PlaceSnapshotRepository() {
        @Override
        public List<UUID> stale(Instant olderThan, int limit) {
          askedBefore = olderThan;
          askedLimit = limit;
          return List.of(renamed, removed, broken);
        }

        @Override
        public void refresh(PlaceSnapshot fresh, Instant now) {
          calls.add("refresh " + fresh.name() + " " + now);
        }

        @Override
        public void markMissing(UUID placeId, Instant now) {
          calls.add("missing " + placeId + " " + now);
        }
      };

  private final Map<UUID, Supplier<Optional<PlaceSnapshot>>> answers =
      Map.of(
          renamed,
          () ->
              Optional.of(
                  new PlaceSnapshot(
                      renamed, "Làng Lô Lô Chải", null, null, null, null, null, null, false, NOW)),
          removed,
          Optional::empty,
          broken,
          () -> {
            throw new DependencyUnavailableException("place-service", new RuntimeException());
          });

  @Test
  void refreshesFoundPlacesMarksRemovedOnesAndSkipsFailures() {
    var useCase =
        new PlaceSnapshotRefreshUseCase(
            id -> answers.get(id).get(), store, TX, Clock.fixed(NOW, ZoneOffset.UTC));

    RefreshResult result = useCase.refresh();

    assertThat(askedBefore).isEqualTo(NOW.minus(Duration.ofHours(24)));
    assertThat(askedLimit).isEqualTo(50);
    assertThat(calls)
        .containsExactly("refresh Làng Lô Lô Chải " + NOW, "missing " + removed + " " + NOW);
    assertThat(result).isEqualTo(new RefreshResult(1, 1, 1));
  }
}
