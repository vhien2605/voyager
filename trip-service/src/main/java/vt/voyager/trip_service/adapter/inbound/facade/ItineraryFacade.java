package vt.voyager.trip_service.adapter.inbound.facade;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import vt.voyager.trip_service.adapter.inbound.restful.dto.request.ActivityRequest;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.ActivityResponse;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.DayResponse;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.ItineraryResponse;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.LegResponse;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.PhotoResponse;
import vt.voyager.trip_service.application.dto.ItineraryView;
import vt.voyager.trip_service.application.usecase.ItineraryUseCase;
import vt.voyager.trip_service.domain.exception.InvalidInputException;
import vt.voyager.trip_service.domain.value.ActivityInput;
import vt.voyager.trip_service.domain.value.ActivityPatch;

/** Cửa từ REST vào use case lịch trình (C-07); đọc và kiểm dạng của request. */
@Component
public class ItineraryFacade {
  private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

  private final ItineraryUseCase itineraries;

  public ItineraryFacade(ItineraryUseCase itineraries) {
    this.itineraries = itineraries;
  }

  public ItineraryResponse view(UUID user, UUID tripId) {
    return response(itineraries.view(user, tripId));
  }

  public ItineraryResponse add(UUID user, UUID tripId, long expected, ActivityRequest request) {
    var input =
        ActivityInput.of(
            uuid("placeId", request.placeId()),
            request.title(),
            request.dayIndex(),
            time("startTime", request.startTime()),
            time("endTime", request.endTime()),
            request.note());
    return response(itineraries.add(user, tripId, expected, input));
  }

  /** {@code ActivityPatch}: chỉ khoá có mặt được đổi; {@code "dayIndex": null} là Unscheduled. */
  public ItineraryResponse update(
      UUID user, UUID tripId, UUID activityId, long expected, JsonNode body) {
    if (body == null || !body.isObject()) {
      throw new InvalidInputException("body", "UNREADABLE");
    }
    var patch =
        ActivityPatch.of(
            body.has("dayIndex"),
            integer(body, "dayIndex"),
            integer(body, "position"),
            time("startTime", text(body, "startTime")),
            time("endTime", text(body, "endTime")),
            bool(body, "clearTime"),
            body.has("note"),
            text(body, "note"),
            body.has("title"),
            text(body, "title"));
    return response(itineraries.update(user, tripId, activityId, expected, patch));
  }

  public ItineraryResponse remove(UUID user, UUID tripId, UUID activityId, long expected) {
    return response(itineraries.remove(user, tripId, activityId, expected));
  }

  static Integer integer(JsonNode body, String field) {
    JsonNode node = body.get(field);
    if (node == null || node.isNull()) {
      return null;
    }
    if (!node.isIntegralNumber() || !node.canConvertToInt()) {
      throw new InvalidInputException(field, "INVALID");
    }
    return node.asInt();
  }

  static String text(JsonNode body, String field) {
    JsonNode node = body.get(field);
    if (node == null || node.isNull()) {
      return null;
    }
    if (!node.isString()) {
      throw new InvalidInputException(field, "INVALID");
    }
    return node.asString();
  }

  static boolean bool(JsonNode body, String field) {
    JsonNode node = body.get(field);
    if (node == null || node.isNull()) {
      return false;
    }
    if (!node.isBoolean()) {
      throw new InvalidInputException(field, "INVALID");
    }
    return node.asBoolean();
  }

  static UUID uuid(String field, String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    try {
      return UUID.fromString(value.strip());
    } catch (IllegalArgumentException e) {
      throw new InvalidInputException(field, "INVALID");
    }
  }

  static LocalTime time(String field, String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    try {
      return LocalTime.parse(value.strip(), HH_MM);
    } catch (DateTimeParseException e) {
      throw new InvalidInputException(field, "INVALID");
    }
  }

  static String text(LocalTime time) {
    return time == null ? null : time.format(HH_MM);
  }

  static ItineraryResponse response(ItineraryView view) {
    var days =
        view.days().stream()
            .map(
                d ->
                    new DayResponse(
                        d.index(),
                        d.date(),
                        d.activities().stream().map(ItineraryFacade::activity).toList(),
                        d.legs().stream()
                            .map(
                                l ->
                                    new LegResponse(
                                        l.fromActivityId(),
                                        l.toActivityId(),
                                        l.durationSeconds(),
                                        l.distanceMeters(),
                                        l.geometry(),
                                        l.source().name()))
                            .toList(),
                        d.warningCount()))
            .toList();
    return new ItineraryResponse(
        view.revision(),
        days,
        view.unscheduled().stream().map(ItineraryFacade::activity).toList(),
        new ItineraryResponse.Summary(
            view.activityCount(), view.travelSeconds(), view.travelMeters()));
  }

  static ActivityResponse activity(ItineraryView.Item item) {
    var a = item.activity();
    var p = a.place();
    var place =
        p == null
            ? null
            : new ActivityResponse.PlaceResponse(
                p.placeId(),
                p.name(),
                p.categories(),
                p.latitude(),
                p.longitude(),
                PhotoResponse.of(p.photo()),
                p.missing());
    return new ActivityResponse(
        a.id(),
        a.kind().name(),
        a.displayTitle(),
        place,
        a.dayIndex(),
        a.position(),
        text(a.startTime()),
        text(a.endTime()),
        a.note(),
        item.warnings().stream()
            .map(
                w ->
                    new ActivityResponse.WarningResponse(
                        w.code(), w.requiredMinutes(), w.openingToday()))
            .toList());
  }
}
