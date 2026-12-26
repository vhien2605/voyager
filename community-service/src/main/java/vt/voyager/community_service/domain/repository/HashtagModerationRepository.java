package vt.voyager.community_service.domain.repository;

import java.util.Set;
import vt.voyager.community_service.domain.aggregate.HashtagDecision;
import vt.voyager.community_service.domain.aggregate.HashtagModeration;

public interface HashtagModerationRepository extends Repository<HashtagModeration> {
  /** Khoá dòng của thẻ tới hết giao dịch; chưa có dòng thì tạo thẻ đang hiện. */
  HashtagModeration lock(String tag);

  /** Lưu trạng thái mới cùng một dòng nhật ký. */
  void save(HashtagModeration moderation, HashtagDecision decision);

  boolean hidden(String tag);

  Set<String> hiddenTags();
}
