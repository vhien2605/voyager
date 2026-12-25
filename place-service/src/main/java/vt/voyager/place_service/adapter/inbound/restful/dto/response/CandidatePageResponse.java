package vt.voyager.place_service.adapter.inbound.restful.dto.response;

import java.util.List;
import vt.voyager.place_service.domain.value.CandidatePage;
import vt.voyager.place_service.domain.value.PlaceId;

/** Hợp đồng JSON của GET /internal/ingest-runs/{id}/candidates. */
public record CandidatePageResponse(List<Item> items, int page, int size, long total) {

  public record Item(
      String osmRef,
      String name,
      List<String> categories,
      double latitude,
      double longitude,
      String outcome,
      String reason,
      String placeId,
      List<String> matches) {}

  public static CandidatePageResponse of(CandidatePage page) {
    var items =
        page.items().stream()
            .map(
                c ->
                    new Item(
                        c.osmRef(),
                        c.name(),
                        c.categories().stream().map(Enum::name).toList(),
                        c.coordinates().latitude(),
                        c.coordinates().longitude(),
                        c.outcome().name(),
                        c.reason(),
                        c.placeId() == null ? null : c.placeId().toString(),
                        c.matches().stream().map(PlaceId::toString).toList()))
            .toList();
    return new CandidatePageResponse(items, page.page(), page.size(), page.total());
  }
}
