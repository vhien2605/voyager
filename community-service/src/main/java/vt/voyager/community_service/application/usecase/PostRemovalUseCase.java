package vt.voyager.community_service.application.usecase;

import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.repository.CommentRepository;
import vt.voyager.community_service.domain.repository.PostRepository;
import vt.voyager.community_service.domain.repository.ReactionRepository;

/**
 * Xoá thật một bài và mọi thứ của nó, dùng chung cho người đăng và kiểm duyệt viên (ADR-005). Chạy
 * trong giao dịch của người gọi, sau khi người gọi đã khoá dòng bài bằng {@link
 * PostRepository#lock}.
 */
@RequiredArgsConstructor
public class PostRemovalUseCase {
  private final PostRepository posts;
  private final ReactionRepository reactions;
  private final CommentRepository comments;
  private final PostShareUseCase shares;

  public void remove(Post locked) {
    // Chỗ duy nhất xoá theo bài: cảm xúc, bình luận, file, hashtag, người được nhắc, lượt chia sẻ
    // của story sau gọi thêm ở đây, trước khi xoá dòng bài.
    reactions.removeAllOfPost(locked.id());
    comments.deleteOfPost(locked.id());
    shares.release(locked);
    posts.remove(locked.id());
  }
}
