package vt.voyager.community_service.application.port.outbound;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.value.Viewer;

/** Đọc bài cho màn hình; bài đọc ra ở đây không ghi lại. */
public interface PostQueryPort {
  /** Trong các mã này, những bài người xem thấy được ở danh sách, mới nhất trước. */
  List<Post> findVisible(Viewer viewer, Collection<UUID> ids);
}
