package vt.voyager.community_service.application.port.outbound;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import vt.voyager.community_service.application.dto.HashtagCount;
import vt.voyager.community_service.application.dto.RecommendationQuery;
import vt.voyager.community_service.domain.value.PostPosition;
import vt.voyager.community_service.domain.value.Viewer;

/**
 * Chỉ mục tìm kiếm của recommend-service. Chỉ trả mã và tên thẻ, không quyết định ai được xem. Mọi
 * phương thức ném {@code SearchUnavailableException} khi không hỏi được.
 */
public interface SearchIndexPort {
  /** Bài có đủ các từ, mới nhất trước, đứng sau {@code after}. */
  List<PostPosition> posts(List<String> words, Viewer viewer, PostPosition after, int size);

  /** Mã bài đề xuất theo thứ tự; chờ nhiều nhất 1 giây. */
  List<UUID> recommendations(RecommendationQuery query);

  /** Như {@link #recommendations} cho việc nền: hết chỗ thì bỏ ngay, không đứng chờ. */
  List<UUID> recommendationsIfFree(RecommendationQuery query);

  List<HashtagCount> hashtags(String prefix, Set<String> excluded, int size);

  List<HashtagCount> trending(Set<String> excluded, int minPeople, int size);
}
