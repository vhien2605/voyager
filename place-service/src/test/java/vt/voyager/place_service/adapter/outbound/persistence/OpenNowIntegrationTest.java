package vt.voyager.place_service.adapter.outbound.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import vt.voyager.place_service.adapter.EmptyCatalogTestSupport;
import vt.voyager.place_service.domain.OpeningHoursCases;

/** TC-008: {@code openNow} trong SQL cho cùng tập Place mở như domain (TC-001), cùng fixture. */
class OpenNowIntegrationTest extends EmptyCatalogTestSupport {
  static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");

  @BeforeEach
  void insertSharedCases() {
    OpeningHoursCases.places()
        .forEach(
            (name, periods) -> {
              UUID id = UUID.randomUUID();
              insertPlace(id, name);
              for (var p : periods) {
                jdbc.update(
                    "insert into opening_periods(place_id, day_of_week, opens, closes, all_day)"
                        + " values (?, ?, ?, ?, ?)",
                    id,
                    p.dayOfWeek(),
                    p.opens(),
                    p.closes(),
                    p.allDay());
              }
            });
  }

  static Stream<Arguments> moments() {
    return OpeningHoursCases.moments().entrySet().stream()
        .map(e -> Arguments.of(e.getKey(), e.getValue()));
  }

  @ParameterizedTest(name = "{0} → {1}")
  @MethodSource("moments")
  void sqlAgreesWithTheDomainTable(LocalDateTime at, Set<String> expected) {
    // Thời điểm của bảng là giờ Việt Nam; service nhận Instant và tự đổi múi giờ.
    clock.set(at.atZone(VIETNAM).toInstant());

    String body = get("/api/places?openNow=true&size=50");

    java.util.List<String> names = JsonPath.read(body, "$.items[*].name");
    assertThat(new TreeSet<>(names))
        .isEqualTo(new TreeSet<>(expected));
  }

  @Test
  void openNowFalseKeepsEveryPlace() {
    clock.set(LocalDateTime.of(2026, 12, 28, 2, 0).atZone(VIETNAM).toInstant());

    assertThat(JsonPath.<Integer>read(get("/api/places?openNow=false"), "$.total")).isEqualTo(6);
    assertThat(JsonPath.<Integer>read(get("/api/places"), "$.total")).isEqualTo(6);
  }
}
