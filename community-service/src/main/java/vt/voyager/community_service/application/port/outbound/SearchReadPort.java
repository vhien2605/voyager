package vt.voyager.community_service.application.port.outbound;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/** Đối chiếu câu trả lời của chỉ mục với bài gốc. */
public interface SearchReadPort {
  /** Trong các mã này, những bài đã hiện mà người xem thấy được ở danh sách. */
  List<Post> findPublished(Viewer viewer, Collection<UUID> ids);

  /** Trong các thẻ này, những thẻ còn ít nhất một bài Công khai đang hiện. */
  Set<String> livePublic(Collection<String> tags, Set<UserId> locked);
}
