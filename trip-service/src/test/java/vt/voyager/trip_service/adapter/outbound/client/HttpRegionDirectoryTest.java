package vt.voyager.trip_service.adapter.outbound.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import vt.voyager.trip_service.adapter.FakePlaceService;
import vt.voyager.trip_service.adapter.MutableClock;
import vt.voyager.trip_service.domain.exception.DependencyUnavailableException;
import vt.voyager.trip_service.domain.value.DestinationCode;
import vt.voyager.trip_service.domain.value.DestinationKind;
import vt.voyager.trip_service.domain.value.DestinationRef;

/** TC-002 bước 5: cache 1 giờ, lỗi khi chưa có cache thì 503, có bản cũ thì dùng bản cũ. */
class HttpRegionDirectoryTest {
  private static final FakePlaceService PLACES = new FakePlaceService();
  private final MutableClock clock = new MutableClock();
  private final HttpRegionDirectory regions =
      new HttpRegionDirectory(RestClient.create(), PLACES.url(), Duration.ofHours(1), clock);

  @AfterEach
  void reset() {
    PLACES.reset();
  }

  private static DestinationCode province(String code) {
    return new DestinationCode(DestinationKind.PROVINCE, code);
  }

  @Test
  void findsProvincesAndDestinationsByKind() {
    assertThat(regions.find(province("TUYEN_QUANG")))
        .hasValue(new DestinationRef(DestinationKind.PROVINCE, "TUYEN_QUANG", "Tuyên Quang"));
    assertThat(regions.find(new DestinationCode(DestinationKind.DESTINATION, "HOI_AN")))
        .hasValue(new DestinationRef(DestinationKind.DESTINATION, "HOI_AN", "Hội An"));
    // HOI_AN là Destination, không phải Province.
    assertThat(regions.find(province("HOI_AN"))).isEmpty();
    assertThat(regions.find(province("ATLANTIS"))).isEmpty();
  }

  @Test
  void cachedForTtlThenReloaded() {
    clock.pin(Instant.parse("2027-01-01T00:00:00Z"));
    regions.find(province("DA_NANG"));
    regions.find(province("DA_NANG"));
    assertThat(PLACES.regionCalls).hasValue(1);
    clock.pin(Instant.parse("2027-01-01T00:59:59Z"));
    regions.find(province("DA_NANG"));
    assertThat(PLACES.regionCalls).hasValue(1);
    clock.pin(Instant.parse("2027-01-01T01:00:00Z"));
    regions.find(province("DA_NANG"));
    assertThat(PLACES.regionCalls).hasValue(2);
  }

  @Test
  void failureWithoutCacheIs503() {
    PLACES.regionStatus = 500;
    assertThatThrownBy(() -> regions.find(province("DA_NANG")))
        .isInstanceOf(DependencyUnavailableException.class);
  }

  @Test
  void failureWithStaleCacheUsesIt() {
    clock.pin(Instant.parse("2027-01-01T00:00:00Z"));
    regions.find(province("DA_NANG"));
    PLACES.regionStatus = 503;
    clock.pin(Instant.parse("2027-01-01T05:00:00Z"));
    assertThat(regions.find(province("DA_NANG"))).isPresent();
    // Đã thử tải lại (bản cũ hết hạn) nhưng vẫn trả bản cũ.
    assertThat(PLACES.regionCalls.get()).isGreaterThanOrEqualTo(2);
  }

  @Test
  void bodyWithoutListsIsAFailure() {
    PLACES.regionStatus = 200; // trả "{}"
    assertThatThrownBy(() -> regions.find(province("DA_NANG")))
        .isInstanceOf(DependencyUnavailableException.class);
  }
}
