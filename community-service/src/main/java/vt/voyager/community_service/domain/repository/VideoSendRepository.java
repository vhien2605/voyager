package vt.voyager.community_service.domain.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.VideoUse;

/** Các lượt video của từng người. */
public interface VideoSendRepository {
  /** Khoá người này tới hết giao dịch. Luôn lấy trước khoá cuộc trò chuyện. */
  void lock(UserId owner);

  List<VideoUse> uses(UserId owner);

  void add(UUID attachmentId, UserId owner, Instant askedAt);

  void markSent(UUID attachmentId, Instant at);

  /** Xoá tối đa {@code limit} lượt gửi (hoặc xin, nếu chưa gửi) trước {@code before}. */
  int removeOld(Instant before, int limit);
}
