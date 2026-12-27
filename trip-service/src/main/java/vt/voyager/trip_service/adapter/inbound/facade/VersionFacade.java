package vt.voyager.trip_service.adapter.inbound.facade;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.ItineraryResponse;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.MemberResponse;
import vt.voyager.trip_service.adapter.inbound.restful.dto.response.VersionResponse;
import vt.voyager.trip_service.application.dto.VersionSummary;
import vt.voyager.trip_service.application.usecase.VersionUseCase;
import vt.voyager.trip_service.domain.exception.InvalidInputException;

/** Cửa từ REST vào use case phiên bản lịch trình (C-07). */
@Component
public class VersionFacade {
  private final VersionUseCase versions;

  public VersionFacade(VersionUseCase versions) {
    this.versions = versions;
  }

  /** Phiên bản vừa lưu và Revision mới của Trip (cho ETag). */
  public record Saved(VersionResponse version, long revision) {}

  public List<VersionResponse> list(UUID user, UUID tripId) {
    return versions.list(user, tripId).stream().map(VersionFacade::response).toList();
  }

  /** Body {@code {note?}}; vắng body là không có ghi chú. */
  public Saved save(UUID user, UUID tripId, long expected, JsonNode body) {
    if (body != null && !body.isNull() && !body.isObject()) {
      throw new InvalidInputException("body", "UNREADABLE");
    }
    String note = body == null || body.isNull() ? null : ItineraryFacade.text(body, "note");
    var saved = versions.save(user, tripId, expected, note);
    return new Saved(response(saved.summary()), saved.revision());
  }

  public ItineraryResponse preview(UUID user, UUID tripId, int number) {
    return ItineraryFacade.response(versions.preview(user, tripId, number));
  }

  public ItineraryResponse restore(UUID user, UUID tripId, int number, long expected) {
    return ItineraryFacade.response(versions.restore(user, tripId, number, expected));
  }

  static VersionResponse response(VersionSummary summary) {
    var v = summary.version();
    var role = summary.createdByRole();
    return new VersionResponse(
        v.number(),
        v.kind().name(),
        v.note(),
        new MemberResponse(v.createdBy(), role == null ? null : role.name(), null, null, null),
        v.createdAt(),
        v.activityCount(),
        summary.latest());
  }
}
