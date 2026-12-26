package vt.voyager.community_service.application.usecase;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.exception.PostPublishingException;
import vt.voyager.community_service.domain.exception.PostUnavailableException;
import vt.voyager.community_service.domain.port.CirclePort;
import vt.voyager.community_service.domain.port.UserDirectoryPort;
import vt.voyager.community_service.domain.repository.PostRepository;
import vt.voyager.community_service.domain.value.Access;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/**
 * Cửa vào một bài cho mọi thao tác đọc và ghi; không xem được thì luôn là {@link
 * PostUnavailableException}. {@code viewer}, {@code requireReadable}, {@code requireFull} gọi mạng
 * nên phải xong trước khi mở giao dịch; {@code lock} thì chạy trong giao dịch và không gọi mạng.
 */
@RequiredArgsConstructor
public class PostAccessUseCase {
  private final PostRepository posts;
  private final CirclePort circles;
  private final UserDirectoryPort directory;

  public Viewer viewer(UserId me, boolean moderator) {
    return new Viewer(me, circles.of(me), moderator);
  }

  /** Để đọc bằng link: kiểm duyệt viên đang chặn nhau cũng vào được. */
  public Post requireReadable(Viewer viewer, UUID postId) {
    return require(viewer, postId, Access.READ_ONLY);
  }

  /** Để bày tỏ, bình luận, chia sẻ, sửa; bài của mình chưa đăng xong thì 409. */
  public Post requireFull(Viewer viewer, UUID postId) {
    return live(require(viewer, postId, Access.FULL));
  }

  /** Như {@link #requireFull} nhưng nhận cả bài chưa đăng xong: để xoá, đăng lại, bỏ. */
  public Post requireEvenUnpublished(Viewer viewer, UUID postId) {
    return require(viewer, postId, Access.FULL);
  }

  /**
   * Khoá dòng bài rồi kiểm lại quyền tương tác. Gọi sau {@link #requireFull}: việc người đăng không
   * bị khoá đã được hỏi ở đó.
   */
  public Post lock(Viewer viewer, UUID postId) {
    return posts
        .lock(new PostId(postId))
        .filter(it -> viewer.access(it, true, false) == Access.FULL)
        .map(PostAccessUseCase::live)
        .orElseThrow(PostUnavailableException::new);
  }

  /** Chỉ người đăng qua được cửa quyền tới đây với một bài chưa hiện. */
  private static Post live(Post post) {
    if (!post.published()) {
      throw new PostPublishingException();
    }
    return post;
  }

  private Post require(Viewer viewer, UUID postId, Access least) {
    // Xét luật trước, hỏi tên sau: bài không được xem và bài không có trả lời như nhau cả khi API
    // tên đang hỏng.
    var post =
        posts
            .find(new PostId(postId))
            .filter(it -> viewer.access(it, true, true).compareTo(least) >= 0)
            .orElseThrow(PostUnavailableException::new);
    var author = post.authorId();
    if (!author.equals(viewer.user())
        && !directory.require(List.of(author)).containsKey(author)) {
      throw new PostUnavailableException();
    }
    return post;
  }
}
