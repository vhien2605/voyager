package vt.voyager.recommend_service.application.port.outbound;

import java.util.List;
import java.util.UUID;
import vt.voyager.recommend_service.application.dto.HashtagActivity;
import vt.voyager.recommend_service.application.dto.SourcePost;
import vt.voyager.recommend_service.application.dto.SourcePosts;

/** API nội bộ của community-service. Lỗi thì ném, không bao giờ trả thiếu. */
public interface PostSourcePort {

  /** Bài không còn nữa thì vắng trong kết quả. Tối đa 100 mã. */
  List<SourcePost> lookup(List<UUID> ids);

  /** Theo mã bài, sau {@code after} nếu có. */
  SourcePosts page(UUID after, int limit);

  HashtagActivity activity(String after, int size);
}
