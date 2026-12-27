package vt.voyager.trip_service.adapter.outbound.persistence.converter;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.trip_service.domain.value.ActivityKind;
import vt.voyager.trip_service.domain.value.DestinationKind;
import vt.voyager.trip_service.domain.value.DestinationRef;
import vt.voyager.trip_service.domain.value.ItinerarySnapshot;
import vt.voyager.trip_service.domain.value.Photo;
import vt.voyager.trip_service.domain.value.PlaceSnapshot;

/**
 * Cột {@code itinerary_versions.snapshot} (jsonb) theo định dạng {@code schemaVersion: 1}: điểm
 * đến, Activity với giờ "HH:mm" và đủ trường Place Snapshot. Số phiên bản lạ thì không đọc nội dung.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SnapshotJson(
    int schemaVersion, List<DestinationJson> destinations, List<EntryJson> activities) {

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record DestinationJson(String kind, String code, String name) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record EntryJson(
      String kind,
      String title,
      PlaceJson place,
      Integer dayIndex,
      int position,
      String startTime,
      String endTime,
      String note) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record PlaceJson(
      UUID placeId,
      String name,
      List<String> categories,
      Double latitude,
      Double longitude,
      OpeningHoursJson openingHours,
      Integer suggestedDurationMinutes,
      Photo photo,
      boolean missing,
      Instant refreshedAt) {}

  public static String write(JsonMapper json, ItinerarySnapshot snapshot) {
    return json.writeValueAsString(of(snapshot));
  }

  public static ItinerarySnapshot read(JsonMapper json, String text) {
    JsonNode node = json.readTree(text);
    int version = node.path("schemaVersion").asInt(0);
    if (version != ItinerarySnapshot.SCHEMA_VERSION) {
      return ItinerarySnapshot.unsupported(version);
    }
    return json.treeToValue(node, SnapshotJson.class).toDomain();
  }

  static SnapshotJson of(ItinerarySnapshot s) {
    return new SnapshotJson(
        s.schemaVersion(),
        s.destinations().stream()
            .map(d -> new DestinationJson(d.kind().name(), d.code(), d.name()))
            .toList(),
        s.activities().stream()
            .map(
                e ->
                    new EntryJson(
                        e.kind().name(),
                        e.title(),
                        e.place() == null ? null : place(e.place()),
                        e.dayIndex(),
                        e.position(),
                        text(e.startTime()),
                        text(e.endTime()),
                        e.note()))
            .toList());
  }

  ItinerarySnapshot toDomain() {
    return new ItinerarySnapshot(
        schemaVersion,
        destinations == null
            ? List.of()
            : destinations.stream()
                .map(d -> new DestinationRef(DestinationKind.valueOf(d.kind()), d.code(), d.name()))
                .toList(),
        activities == null
            ? List.of()
            : activities.stream()
                .map(
                    e ->
                        new ItinerarySnapshot.Entry(
                            ActivityKind.valueOf(e.kind()),
                            e.title(),
                            e.place() == null ? null : place(e.place()),
                            e.dayIndex(),
                            e.position(),
                            time(e.startTime()),
                            time(e.endTime()),
                            e.note()))
                .toList());
  }

  private static PlaceJson place(PlaceSnapshot p) {
    return new PlaceJson(
        p.placeId(),
        p.name(),
        p.categories(),
        p.latitude(),
        p.longitude(),
        OpeningHoursJson.of(p.openingHours()),
        p.suggestedDurationMinutes(),
        p.photo(),
        p.missing(),
        p.refreshedAt());
  }

  private static PlaceSnapshot place(PlaceJson p) {
    return new PlaceSnapshot(
        p.placeId(),
        p.name(),
        p.categories(),
        p.latitude(),
        p.longitude(),
        p.openingHours() == null ? null : p.openingHours().toDomain(),
        p.suggestedDurationMinutes(),
        p.photo(),
        p.missing(),
        p.refreshedAt());
  }

  private static String text(LocalTime time) {
    return time == null ? null : time.toString();
  }

  private static LocalTime time(String text) {
    return text == null ? null : LocalTime.parse(text);
  }
}
