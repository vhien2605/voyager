package vt.voyager.community_service.domain.repository;

import java.util.Optional;
import java.util.UUID;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.UserId;

public interface PostRepository extends Repository<Post> {
  void add(Post post);

  /** Không xét quyền; người gọi phải hỏi {@code Viewer}. */
  Optional<Post> find(PostId id);

  Optional<Post> findByClient(UserId author, UUID clientPostId);

  /** Khoá dòng bài tới hết giao dịch. */
  Optional<Post> lock(PostId id);

  /** Ghi chữ, mức xem, bình luận đóng mở, bài hỏng, version và giờ sửa; số đếm không đụng tới. */
  void save(Post post);

  /** Ghi các số đếm và revision; chữ không đụng tới. */
  void saveCounts(Post post);

  /** Chỉ xoá dòng bài; xoá cả bài đi qua {@code PostRemovalUseCase}. */
  void remove(PostId id);
}
