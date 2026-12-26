package vt.voyager.place_service.domain.port;

import java.util.List;
import vt.voyager.place_service.domain.value.ProviderPhoto;

/** Nguồn ảnh provider (lát này là Google Places). */
public interface ProviderPhotoSource {

  /**
   * Tối đa {@code max} ảnh của Place bên provider, theo thứ tự của provider.
   *
   * @throws vt.voyager.place_service.domain.exception.ProviderPhotoUnavailableException khi lỗi
   *     hoặc quá thời hạn
   */
  List<ProviderPhoto> fetch(String externalId, int max);

  /** Sai khi không có key: trang không bao giờ báo có ảnh provider (FR-011 tiêu chí 5). */
  default boolean enabled() {
    return true;
  }
}
