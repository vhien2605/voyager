package vt.voyager.place_service.domain.port;

import java.net.URI;
import vt.voyager.place_service.domain.value.FetchedImage;

/** Bucket ảnh của Place. Lỗi ghi hoặc xoá ném {@code PhotoUnavailableException}. */
public interface PhotoStorage {
  void put(String key, FetchedImage image);

  void delete(String key);

  /** URL công khai, trình duyệt tải thẳng không cần xác thực. */
  URI publicUrl(String key);
}
