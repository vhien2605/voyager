package vt.voyager.place_service.adapter.inbound.facade;

import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.stereotype.Component;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.PlaceDetailResponse;
import vt.voyager.place_service.application.dto.PlaceDetailResult;
import vt.voyager.place_service.application.port.inbound.PlaceQueryPort;
import vt.voyager.place_service.domain.value.DayHours;
import vt.voyager.place_service.domain.value.OpeningPeriod;
import vt.voyager.place_service.domain.value.PlaceId;

/** Cửa duy nhất từ inbound vào application cho truy vấn Place; đổi kết quả sang hợp đồng JSON. */
@Component
public class PlaceQueryFacade {
  private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

  private final PlaceQueryPort port;

  public PlaceQueryFacade(PlaceQueryPort port) {
    this.port = port;
  }

  public PlaceDetailResponse detail(PlaceId id) {
    return toResponse(port.detail(id));
  }

  private static PlaceDetailResponse toResponse(PlaceDetailResult r) {
    var coordinates = r.coordinates();
    var price = r.ticketPrice();
    return new PlaceDetailResponse(
        r.id().toString(),
        r.name(),
        r.description(),
        r.area().name(),
        r.address(),
        r.categories().stream().map(Enum::name).toList(),
        coordinates == null ? null : coordinates.latitude(),
        coordinates == null ? null : coordinates.longitude(),
        new PlaceDetailResponse.OpeningHours(
            r.openingHoursKnown(), r.openingDays().stream().map(PlaceQueryFacade::day).toList()),
        price == null
            ? null
            : new PlaceDetailResponse.TicketPrice(price.minVnd(), price.maxVnd(), price.note()),
        r.suggestedDurationMinutes(),
        List.of(),
        r.dataUpdatedOn().toString(),
        r.providerPhotosAvailable());
  }

  private static PlaceDetailResponse.Day day(DayHours d) {
    return new PlaceDetailResponse.Day(
        d.dayOfWeek(), d.periods().stream().map(PlaceQueryFacade::period).toList());
  }

  private static PlaceDetailResponse.Period period(OpeningPeriod p) {
    return p.allDay()
        ? new PlaceDetailResponse.Period(null, null, true)
        : new PlaceDetailResponse.Period(p.opens().format(HH_MM), p.closes().format(HH_MM), false);
  }
}
