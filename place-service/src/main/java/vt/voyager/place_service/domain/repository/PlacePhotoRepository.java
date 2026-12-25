package vt.voyager.place_service.domain.repository;

import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import vt.voyager.place_service.domain.value.PhotoImportOutcome;
import vt.voyager.place_service.domain.value.PhotoImportTask;

public interface PlacePhotoRepository {
  /**
   * Khoá một ảnh cần xử lý (PENDING, FAILED còn lượt thử, hoặc REMOVED còn object) mà các lượt khác
   * chưa khoá, bỏ qua {@code skip}; gọi {@code work} trong lúc giữ khoá rồi ghi kết quả. Trả
   * {@code null} khi không còn ảnh nào, ngược lại trả id của ảnh đã xử lý.
   */
  UUID processNext(Set<UUID> skip, Function<PhotoImportTask, PhotoImportOutcome> work);
}
