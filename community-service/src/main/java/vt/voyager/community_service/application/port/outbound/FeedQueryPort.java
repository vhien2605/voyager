package vt.voyager.community_service.application.port.outbound;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import vt.voyager.community_service.application.dto.FeedSlice;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.value.PostPosition;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/**
 * Các danh sách bài. Câu nào cũng chỉ trả bài người xem thấy được và nằm trong {@code slice}, mới
 * nhất trước, đứng sau {@code after} (trống là từ đầu), nhiều nhất {@code limit} bài. Chưa bỏ người
 * đăng bị khoá.
 */
public interface FeedQueryPort {
  /**
   * Của những người trong {@code authors}, chỉ tìm trong một số có hạn bài mới nhất của cả hệ
   * thống: trả thiếu {@code limit} không có nghĩa là hết bài.
   */
  List<Post> amongNewest(
      Viewer viewer, Set<UserId> authors, FeedSlice slice, PostPosition after, int limit);

  /** Của những người trong {@code authors}, hỏi từng người theo chỉ mục: đủ mọi bài. */
  List<Post> byAuthors(
      Viewer viewer, Set<UserId> authors, FeedSlice slice, PostPosition after, int limit);

  /** Trong những mã {@code ids}, bài của những người trong {@code authors}. */
  List<Post> byIds(
      Viewer viewer,
      Set<UserId> authors,
      Set<UUID> ids,
      FeedSlice slice,
      PostPosition after,
      int limit);

  /** Của mọi người trừ {@code excluded}. */
  List<Post> fromOthers(
      Viewer viewer, Set<UserId> excluded, FeedSlice slice, PostPosition after, int limit);
}
