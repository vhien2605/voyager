package vt.voyager.place_service.adapter.inbound.restful.controller;

import java.util.List;
import org.springframework.http.HttpMethod;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.place_service.adapter.inbound.facade.PlaceQueryFacade;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.PlaceDetailResponse;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.PlacePageResponse;
import vt.voyager.place_service.domain.criteria.PlaceSearchCriteria;
import vt.voyager.place_service.domain.value.PlaceId;

/** Danh mục Place chỉ đọc: mọi phương thức ghi trả 405 (NFR-004). */
@RestController
@RequestMapping("/api/places")
public class PlaceController {
  private final PlaceQueryFacade facade;

  public PlaceController(PlaceQueryFacade facade) {
    this.facade = facade;
  }

  @GetMapping
  public PlacePageResponse search(
      @RequestParam(required = false) String q,
      @RequestParam(required = false) String page,
      @RequestParam(required = false) String size) {
    // Tham số thô được kiểm ở đây: request sai không chạm tới use case.
    return facade.search(PlaceSearchCriteria.parse(q, page, size));
  }

  @GetMapping("/{placeId}")
  public PlaceDetailResponse detail(@PathVariable String placeId) {
    // Kiểm định dạng trước khi vào facade: request sai không chạm tới use case.
    return facade.detail(PlaceId.parse(placeId));
  }

  @RequestMapping(
      path = {"", "/{placeId}"},
      method = {RequestMethod.POST, RequestMethod.PUT, RequestMethod.PATCH, RequestMethod.DELETE})
  public void readOnly(HttpMethod method)
      throws HttpRequestMethodNotSupportedException {
    throw new HttpRequestMethodNotSupportedException(method.name(), List.of("GET"));
  }
}
