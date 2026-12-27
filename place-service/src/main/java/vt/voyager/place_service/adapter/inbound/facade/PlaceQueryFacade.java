package vt.voyager.place_service.adapter.inbound.facade;

import java.time.format.DateTimeFormatter;
import org.springframework.stereotype.Component;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.PlaceDetailResponse;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.PlaceFiltersResponse;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.PlacePageResponse;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.RegionOption;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.RegionsResponse;
import vt.voyager.place_service.domain.criteria.PlaceSearchCriteria;
import vt.voyager.place_service.application.dto.PlaceDetailResult;
import vt.voyager.place_service.application.port.inbound.PlaceFiltersPort;
import vt.voyager.place_service.application.port.inbound.PlaceQueryPort;
import vt.voyager.place_service.application.port.inbound.RegionsPort;
import vt.voyager.place_service.application.port.inbound.SearchPlacesPort;
import vt.voyager.place_service.domain.value.DayHours;
import vt.voyager.place_service.domain.value.OpeningPeriod;
import vt.voyager.place_service.domain.value.PlaceId;

/** Cửa duy nhất từ inbound vào application cho truy vấn Place; đổi kết quả sang hợp đồng JSON. */
@Component
public class PlaceQueryFacade {
  private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

  private final PlaceQueryPort port;
  private final SearchPlacesPort searchPort;
  private final PlaceFiltersPort filtersPort;
  private final RegionsPort regionsPort;

  public PlaceQueryFacade(
      PlaceQueryPort port,
      SearchPlacesPort searchPort,
      PlaceFiltersPort filtersPort,
      RegionsPort regionsPort) {
    this.port = port;
    this.searchPort = searchPort;
    this.filtersPort = filtersPort;
    this.regionsPort = regionsPort;
  }

  public RegionsResponse regions() {
    var result = regionsPort.regions();
    return new RegionsResponse(
        result.provinces().stream()
            .map(p -> new RegionsResponse.Region(p.code().value(), p.shortName()))
            .toList(),
        result.destinations().stream()
            .map(
                d ->
                    new RegionsResponse.DestinationRegion(
                        d.code().value(), d.label(), d.province().value()))
            .toList());
  }

  public PlaceFiltersResponse filters() {
    var result = filtersPort.filters();
    return new PlaceFiltersResponse(
        result.categories().stream()
            .map(c -> new PlaceFiltersResponse.Option(c.name(), c.label()))
            .toList(),
        result.areas().stream()
            .map(a -> new PlaceFiltersResponse.Option(a.name(), a.label()))
            .toList(),
        result.provinces().stream()
            .map(p -> new PlaceFiltersResponse.Option(p.code().value(), p.label()))
            .toList(),
        result.destinations().stream()
            .map(
                d ->
                    new PlaceFiltersResponse.DestinationOption(
                        d.code().value(), d.label(), d.province().value()))
            .toList());
  }

  public PlacePageResponse search(PlaceSearchCriteria criteria) {
    var result = searchPort.search(criteria);
    var items =
        result.items().stream()
            .map(
                i ->
                    new PlacePageResponse.Item(
                        i.id().toString(),
                        i.name(),
                        i.region().legacyArea(),
                        RegionOption.province(i.region()),
                        RegionOption.destination(i.region()),
                        i.categories().stream().map(Enum::name).toList(),
                        i.thumbnailUrl(),
                        i.dataSources().stream().map(Enum::name).toList()))
            .toList();
    return new PlacePageResponse(items, result.page(), result.size(), result.total());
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
        r.region().legacyArea(),
        RegionOption.province(r.region()),
        RegionOption.destination(r.region()),
        r.address(),
        r.website(),
        r.categories().stream().map(Enum::name).toList(),
        coordinates == null ? null : coordinates.latitude(),
        coordinates == null ? null : coordinates.longitude(),
        new PlaceDetailResponse.OpeningHours(
            r.openingHoursKnown(), r.openingDays().stream().map(PlaceQueryFacade::day).toList()),
        price == null
            ? null
            : new PlaceDetailResponse.TicketPrice(price.minVnd(), price.maxVnd(), price.note()),
        r.suggestedDurationMinutes(),
        r.photos().stream()
            .map(
                ph ->
                    new PlaceDetailResponse.Photo(
                        ph.thumbnailUrl().toString(),
                        ph.displayUrl().toString(),
                        ph.author(),
                        ph.license(),
                        ph.licenseUrl(),
                        ph.sourceUrl(),
                        ph.source()))
            .toList(),
        r.dataUpdatedOn().toString(),
        r.providerPhotosAvailable(),
        r.dataSources().stream().map(Enum::name).toList());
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
