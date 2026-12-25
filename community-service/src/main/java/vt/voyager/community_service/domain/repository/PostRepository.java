package vt.voyager.community_service.domain.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

public interface PostRepository {
  void add(Post post);

  /** Không xét quyền; người gọi phải hỏi {@link Viewer}. */
  Optional<Post> find(UUID id);

  /** Trong các mã này, những bài người xem thấy được ở danh sách, mới nhất trước. */
  List<Post> findVisible(Viewer viewer, Collection<UUID> ids);

  /** Khoá dòng bài tới hết giao dịch. */
  Optional<Post> lock(UUID id);

  /** Khoá theo người đăng tới hết giao dịch; lấy trước khoá video của người đó. */
  void lockAuthor(UserId author);
}
