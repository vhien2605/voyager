package vt.voyager.trip_service.adapter.outbound.persistence.converter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.trip_service.domain.value.ActivityKind;
import vt.voyager.trip_service.domain.value.DestinationKind;
import vt.voyager.trip_service.domain.value.DestinationRef;
import vt.voyager.trip_service.domain.value.ItinerarySnapshot;
import vt.voyager.trip_service.domain.value.OpeningHours;
import vt.voyager.trip_service.domain.value.Photo;
import vt.voyager.trip_service.domain.value.PlaceSnapshot;

/** TC-015: bản chụp ghi ra JSON {@code schemaVersion: 1} rồi đọc lại cho cùng giá trị. */
class SnapshotJsonTest {
  private final JsonMapper json = JsonMapper.builder().build();

  @Test
  void roundTripKeepsEveryField() {
    var hours =
        new OpeningHours(
            true,
            List.of(
                new OpeningHours.Day(
                    1, List.of(new OpeningHours.Period(LocalTime.of(7, 0), LocalTime.of(17, 0), false))),
                new OpeningHours.Day(6, List.of(new OpeningHours.Period(null, null, true)))));
    var place =
        new PlaceSnapshot(
            UUID.randomUUID(),
            "Chùa Cầu",
            List.of("CULTURE", "LANDMARK"),
            15.877,
            108.326,
            hours,
            90,
            new Photo("https://cdn/t.jpg", "https://cdn/d.jpg", "A", "CC BY-SA 4.0", "https://l", "https://s"),
            true,
            Instant.parse("2027-01-02T03:04:05Z"));
    var snapshot =
        new ItinerarySnapshot(
            1,
            List.of(
                new DestinationRef(DestinationKind.DESTINATION, "HOI_AN", "Hội An"),
                new DestinationRef(DestinationKind.PROVINCE, "DA_NANG", "Đà Nẵng")),
            List.of(
                new ItinerarySnapshot.Entry(
                    ActivityKind.PLACE,
                    null,
                    place,
                    1,
                    0,
                    LocalTime.of(8, 0),
                    LocalTime.of(9, 30),
                    "vé"),
                new ItinerarySnapshot.Entry(
                    ActivityKind.CUSTOM, "Mua quà", null, null, 0, null, null, null)));

    String text = SnapshotJson.write(json, snapshot);

    var tree = json.readTree(text);
    assertThat(tree.path("schemaVersion").asInt()).isEqualTo(1);
    assertThat(tree.path("activities").get(0).path("startTime").asString()).isEqualTo("08:00");
    assertThat(tree.path("activities").get(0).path("place").path("name").asString())
        .isEqualTo("Chùa Cầu");
    assertThat(SnapshotJson.read(json, text)).isEqualTo(snapshot);
  }

  @Test
  void unknownSchemaVersionIsNotRead() {
    var read = SnapshotJson.read(json, "{\"schemaVersion\":2,\"days\":[{\"x\":1}]}");

    assertThat(read).isEqualTo(ItinerarySnapshot.unsupported(2));
    assertThat(SnapshotJson.read(json, "{}").schemaVersion()).isZero();
  }

  @Test
  void missingListsReadAsEmpty() {
    var read = SnapshotJson.read(json, "{\"schemaVersion\":1}");

    assertThat(read.destinations()).isEmpty();
    assertThat(read.activities()).isEmpty();
  }
}
