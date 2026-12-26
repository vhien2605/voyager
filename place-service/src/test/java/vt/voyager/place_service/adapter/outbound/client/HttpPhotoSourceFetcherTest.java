package vt.voyager.place_service.adapter.outbound.client;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.util.List;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.adapter.configuration.PhotoImportProperties;
import vt.voyager.place_service.domain.exception.PhotoUnavailableException;

/**
 * place-coverage TASK-005: khi cấu hình tiền tố URL (e2e), job ảnh không gọi host nào khác (C-18),
 * kể cả URL ảnh seed trên Commons thật. Danh sách rỗng giữ hành vi cũ.
 */
class HttpPhotoSourceFetcherTest {

  @Test
  void refusesUrlsOutsideTheConfiguredPrefixesWithoutCallingThem() {
    var fetcher = new HttpPhotoSourceFetcher(new PhotoImportProperties(true, null, List.of("http://127.0.0.1:9/")));

    assertThatThrownBy(() -> fetcher.fetch(URI.create("https://upload.wikimedia.org/wikipedia/commons/a/ab/A.jpg")))
        .isInstanceOf(PhotoUnavailableException.class)
        .hasMessageContaining("không được phép");
  }

  @Test
  void anEmptyListAllowsEveryHost() {
    var fetcher = new HttpPhotoSourceFetcher(new PhotoImportProperties(true, null, List.of()));

    // Cổng 9 không nghe: lỗi là lỗi kết nối, không phải lỗi tiền tố.
    assertThatThrownBy(() -> fetcher.fetch(URI.create("http://127.0.0.1:9/a.jpg")))
        .isInstanceOf(PhotoUnavailableException.class)
        .hasMessageContaining("Không tải được ảnh");
  }
}
