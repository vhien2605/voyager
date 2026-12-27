package vt.voyager.trip_service.domain.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import vt.voyager.trip_service.domain.value.PlaceSnapshot;

/**
 * Place Snapshot trong các Activity, xét theo Place (FR-016). Làm mới không phải sửa lịch trình nên
 * không đổi Revision của Trip.
 */
public interface PlaceSnapshotRepository {
  /** Tối đa {@code limit} Place khác nhau có snapshot làm mới trước {@code olderThan}, cũ nhất trước. */
  List<UUID> stale(Instant olderThan, int limit);

  /** Ghi dữ liệu mới cho mọi Activity của Place, bỏ dấu {@code missing}. */
  void refresh(PlaceSnapshot fresh, Instant now);

  /** place-service báo Place không còn: đánh dấu {@code missing}, giữ dữ liệu cũ. */
  void markMissing(UUID placeId, Instant now);
}
