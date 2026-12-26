package vt.voyager.community_service.domain.repository;

import java.util.List;
import vt.voyager.community_service.domain.value.Mention;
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

  /**
   * Ghi chữ, mức xem, bình luận đóng mở, bài hỏng, version, giờ sửa, giờ đăng, đã hiện chưa và Index
   * version; số đếm không đụng tới.
   */
  void save(Post post);

  /** Ghi các số đếm và revision; chữ không đụng tới. */
  void saveCounts(Post post);

  /**
   * Thay thẻ (tách từ chữ) và người được nhắc của bài. Gọi ngay sau {@link #add} hoặc {@link #save}
   * khi chữ được ghi, trong cùng giao dịch.
   */
  void saveMarks(Post post, List<Mention> mentions);

  /** Người được nhắc đã lưu của bài, để sửa. */
  List<Mention> mentionsOf(PostId id);

  /** Xoá dòng bài cùng thẻ và người được nhắc; xoá cả bài đi qua {@code PostRemovalUseCase}. */
  void remove(PostId id);
}
