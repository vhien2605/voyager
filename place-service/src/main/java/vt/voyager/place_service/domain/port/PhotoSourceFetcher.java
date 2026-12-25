package vt.voyager.place_service.domain.port;

import java.net.URI;
import vt.voyager.place_service.domain.value.FetchedImage;

/** Tải một ảnh từ nguồn CC. */
public interface PhotoSourceFetcher {
  /**
   * Ném {@code PhotoUnavailableException} khi HTTP khác 2xx, hết thời gian, content-type không phải
   * ảnh cho phép hoặc lớn hơn 5 MB (RULE-22).
   */
  FetchedImage fetch(URI source);
}
