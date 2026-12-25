package vt.voyager.place_service.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import vt.voyager.place_service.domain.value.OpeningHours;

/** TC-001: {@code isOpenAt} theo RULE-02, mốc opens tính vào, mốc closes không tính. */
class OpeningHoursTest {

  static Stream<Arguments> moments() {
    return OpeningHoursCases.moments().entrySet().stream()
        .map(e -> Arguments.of(e.getKey(), e.getValue()));
  }

  @ParameterizedTest(name = "{0} → {1}")
  @MethodSource("moments")
  void openPlacesMatchTheSharedTable(LocalDateTime at, Set<String> expected) {
    var open = new TreeSet<String>();
    OpeningHoursCases.places()
        .forEach((name, periods) -> {
          if (new OpeningHours(periods).isOpenAt(at)) {
            open.add(name);
          }
        });
    assertThat(open).isEqualTo(new TreeSet<>(expected));
  }
}
