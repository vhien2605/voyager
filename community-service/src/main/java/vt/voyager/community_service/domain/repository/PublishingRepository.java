package vt.voyager.community_service.domain.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import vt.voyager.community_service.domain.aggregate.Publishing;
import vt.voyager.community_service.domain.value.PostId;

/** Lượt đang chờ hoặc đã hỏng; chỉ được ghi khi đang khoá dòng bài. Xoá bài là mất theo. */
public interface PublishingRepository extends Repository<Publishing> {
  /** Ghi mới, hoặc thay lượt đang có của bài. */
  void save(Publishing publishing);

  Optional<Publishing> find(PostId post);

  List<Publishing> find(Collection<PostId> posts);

  /** Lượt đang chờ đã quá hạn. */
  List<Publishing> overdue(Instant now, int limit);

  /** Lượt hỏng từ trước {@code before}. */
  List<Publishing> failedBefore(Instant before, int limit);

  void remove(PostId post);
}
