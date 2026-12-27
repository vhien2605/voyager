package vt.voyager.place_service.adapter.inbound.restful.controller;

import java.util.List;
import org.springframework.http.HttpMethod;
import org.springframework.util.MultiValueMap;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.place_service.adapter.inbound.facade.PlaceQueryFacade;
import vt.voyager.place_service.adapter.inbound.facade.ProviderPhotoFacade;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.PlaceDetailResponse;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.PlaceFiltersResponse;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.RegionsResponse;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.PlacePageResponse;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.ProviderPhotosResponse;
import vt.voyager.place_service.domain.criteria.PlaceSearchCriteria;
import vt.voyager.place_service.domain.value.PlaceId;

/** Danh mục Place chỉ đọc: mọi phương thức ghi trả 405 (NFR-004). */
@RestController
@RequestMapping("/api/places")
public class PlaceController {
  private final PlaceQueryFacade facade;
  private final ProviderPhotoFacade providerPhotos;

  public PlaceController(PlaceQueryFacade facade, ProviderPhotoFacade providerPhotos) {
    this.facade = facade;
    this.providerPhotos = providerPhotos;
  }

  /**
   * Đọc tham số thô (kể cả giá trị lặp lại, không tách theo dấu phẩy) và kiểm ở đây: request sai
   * không chạm tới use case.
   */
  @GetMapping
  public PlacePageResponse search(@RequestParam MultiValueMap<String, String> params) {
    return facade.search(
        PlaceSearchCriteria.parse(
            params.getFirst("q"),
            params.get("category"),
            params.get("province"),
            params.get("destination"),
            params.get("area"),
            params.get("openNow"),
            params.getFirst("page"),
            params.getFirst("size")));
  }

  @GetMapping("/filters")
  public PlaceFiltersResponse filters() {
    return facade.filters();
  }

  /** Mọi Province và Destination cho ô chọn điểm đến của Trip (ADR-030 của trip-core). */
  @GetMapping("/regions")
  public RegionsResponse regions() {
    return facade.regions();
  }

  @GetMapping("/{placeId}")
  public PlaceDetailResponse detail(@PathVariable String placeId) {
    // Kiểm định dạng trước khi vào facade: request sai không chạm tới use case.
    return facade.detail(PlaceId.parse(placeId));
  }

  /** Gọi riêng sau khi trang chi tiết đã hiện; lỗi của Google không thành mã lỗi (ADR-006). */
  @GetMapping("/{placeId}/provider-photos")
  public ProviderPhotosResponse providerPhotos(@PathVariable String placeId) {
    return providerPhotos.providerPhotos(PlaceId.parse(placeId));
  }

  @RequestMapping(
      path = {"", "/{placeId}"},
      method = {RequestMethod.POST, RequestMethod.PUT, RequestMethod.PATCH, RequestMethod.DELETE})
  public void readOnly(HttpMethod method)
      throws HttpRequestMethodNotSupportedException {
    throw new HttpRequestMethodNotSupportedException(method.name(), List.of("GET"));
  }
}
