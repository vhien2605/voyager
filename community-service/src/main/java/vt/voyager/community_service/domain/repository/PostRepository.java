package vt.voyager.community_service.domain.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

public interface PostRepository {
  void add(Post post);

  Optional<Post> findByClient(UserId author, UUID clientPostId);

  /** Ghi chữ, mức xem, version và giờ sửa; số đếm không đụng tới. */
  void update(Post post);

  /** Số lượt chia sẻ; người gọi đã khoá dòng và đọc số cũ. */
  void setShareCount(UUID id, int count);

  /** Chỉ xoá dòng bài; xoá cả bài đi qua {@code PostRemovalUseCase}. */
  void remove(UUID id);

  /** Giờ của các lần đăng sau mốc này. */
  List<Instant> sendsSince(UserId author, Instant after);

  void addSend(UserId author, Instant at);

  void removeSendsBefore(Instant before);

  /** Không xét quyền; người gọi phải hỏi {@link Viewer}. */
  Optional<Post> find(UUID id);

  /** Trong các mã này, những bài người xem thấy được ở danh sách, mới nhất trước. */
  List<Post> findVisible(Viewer viewer, Collection<UUID> ids);

  /** Khoá dòng bài tới hết giao dịch. */
  Optional<Post> lock(UUID id);

  /** Khoá theo người đăng tới hết giao dịch; lấy trước khoá video của người đó. */
  void lockAuthor(UserId author);
}
