package vt.voyager.community_service.application.dto;

import java.time.Instant;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/**
 * Điều kiện thêm cho một câu đọc danh sách bài: đăng không sau {@code upTo}, đăng sau {@code
 * newerThan} (mốc trống là không giới hạn), không nằm trong {@code except}.
 */
public record FeedSlice(Instant upTo, Instant newerThan, Collection<UUID> except) {
  public static final FeedSlice ALL = new FeedSlice(null, null, Set.of());
}
