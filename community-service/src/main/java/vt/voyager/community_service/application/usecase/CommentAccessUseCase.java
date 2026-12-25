package vt.voyager.community_service.application.usecase;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.port.outbound.CommentQueryPort;
import vt.voyager.community_service.domain.aggregate.Comment;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.exception.CommentUnavailableException;
import vt.voyager.community_service.domain.exception.PostUnavailableException;
import vt.voyager.community_service.domain.port.CirclePort;
import vt.voyager.community_service.domain.port.UserDirectoryPort;
import vt.voyager.community_service.domain.repository.CommentRepository;
import vt.voyager.community_service.domain.value.Circle;
import vt.voyager.community_service.domain.value.CommentId;
import vt.voyager.community_service.domain.value.CommentVisibility;
import vt.voyager.community_service.domain.value.Person;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/**
 * Cửa vào một bình luận cho mọi thao tác đọc và ghi; không xem được bài hay bình luận thì luôn là
 * {@link CommentUnavailableException}. {@code requireFull}, {@code requireReadable},
 * {@code visibility}, {@code authorCircle} gọi mạng nên phải xong trước khi mở giao dịch;
 * {@code lock} thì chạy trong giao dịch và không gọi mạng.
 */
@RequiredArgsConstructor
public class CommentAccessUseCase {
  private final PostAccessUseCase posts;
  private final CommentRepository comments;
  private final CommentQueryPort queries;
  private final CirclePort circles;
  private final UserDirectoryPort directory;

  /** Một bình luận đọc được: chính nó, rồi gốc của nó nếu có. */
  public record Readable(
      CommentVisibility visibility, List<Comment> rows, Map<UserId, Person> people) {}

  public record Interactable(Post post, Comment comment) {}

  /** Để đọc theo mã: kiểm duyệt viên đang chặn nhau cũng vào được. */
  public Readable requireReadable(Viewer viewer, UUID commentId) {
    var comment = find(commentId);
    var post = post(() -> posts.requireReadable(viewer, comment.postId().value()));
    var rule = visibility(viewer, post, true);
    var rows = visible(rule, comment);
    var people =
        directory.require(rows.stream().map(Comment::authorId).collect(Collectors.toSet()));
    // Người viết hoặc người viết gốc bị khoá thì không thấy.
    if (!rows.stream().allMatch(it -> people.containsKey(it.authorId()))) {
      throw new CommentUnavailableException();
    }
    return new Readable(rule, rows, people);
  }

  /** Để sửa, xoá, bày tỏ: người này còn tương tác được với bài và đang thấy bình luận. */
  public Interactable requireFull(Viewer viewer, UUID commentId) {
    var comment = find(commentId);
    var post = post(() -> posts.requireFull(viewer, comment.postId().value()));
    var writers =
        visible(visibility(viewer, post, false), comment).stream()
            .map(Comment::authorId)
            .filter(it -> !it.equals(viewer.user()))
            .distinct()
            .toList();
    if (!directory.require(writers).keySet().containsAll(writers)) {
      throw new CommentUnavailableException();
    }
    return new Interactable(post, comment);
  }

  /** Khoá dòng bài của bình luận rồi kiểm lại quyền tương tác. */
  public Post lock(Viewer viewer, UUID postId) {
    return post(() -> posts.lock(viewer, postId));
  }

  public CommentVisibility visibility(Viewer viewer, Post post, boolean reading) {
    return CommentVisibility.of(viewer, post, authorCircle(viewer, post), reading);
  }

  public Circle authorCircle(Viewer viewer, Post post) {
    return post.authorId().equals(viewer.user()) ? viewer.circle() : circles.of(post.authorId());
  }

  private Comment find(UUID id) {
    return comments.find(new CommentId(id)).orElseThrow(CommentUnavailableException::new);
  }

  /** Không xem được bài cũng là không có bình luận. */
  private static Post post(Supplier<Post> door) {
    try {
      return door.get();
    } catch (PostUnavailableException e) {
      throw new CommentUnavailableException();
    }
  }

  /** Bình luận rồi tới gốc của nó; không hiện được thì lỗi. */
  private List<Comment> visible(CommentVisibility rule, Comment comment) {
    var ids =
        comment.rootId() == null
            ? List.of(comment.id().value())
            : List.of(comment.id().value(), comment.rootId().value());
    var found =
        queries.findVisible(rule, ids).stream()
            .collect(Collectors.toMap(it -> it.id().value(), Function.identity()));
    if (!found.keySet().containsAll(ids)) {
      throw new CommentUnavailableException();
    }
    return ids.stream().map(found::get).toList();
  }
}
