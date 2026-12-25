package vt.voyager.community_service.domain.repository;

import java.time.Instant;
import vt.voyager.community_service.domain.aggregate.VideoQuota;
import vt.voyager.community_service.domain.value.UserId;

/** Các lượt video của từng người. */
public interface VideoQuotaRepository extends Repository<VideoQuota> {
  /** Khoá người này tới hết giao dịch rồi đọc. Luôn lấy trước khoá cuộc trò chuyện. */
  VideoQuota lock(UserId owner);

  /** Chỉ ghi lượt mới và lượt đã đổi. */
  void save(VideoQuota quota);

  /** Xoá tối đa {@code limit} lượt gửi (hoặc xin, nếu chưa gửi) trước {@code before}. */
  int removeOld(Instant before, int limit);
}
