package vt.voyager.community_service.application.usecase;

import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.event.PostIndexChanged;
import vt.voyager.community_service.domain.port.EventPublisherPort;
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
  private final PostFilesUseCase files;
  private final PostShareUseCase shares;
  private final EventPublisherPort events;

  public void remove(Post locked) {
    // Chỗ duy nhất xoá theo bài; posts.remove xoá luôn hashtag và người được nhắc của bài.
    reactions.removeAllOfPost(locked.id());
    comments.deleteOfPost(locked.id());
    files.removeOfPost(locked.id());
    shares.release(locked);
    posts.remove(locked.id());
    // Số sau số cuối cùng của bài, để chỉ mục không nhận lại bản cũ.
    events.publish(new PostIndexChanged(locked.id().value(), locked.indexVersion() + 1));
  }
}
