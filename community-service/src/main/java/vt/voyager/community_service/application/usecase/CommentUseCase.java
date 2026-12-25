package vt.voyager.community_service.application.usecase;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.CommentChange;
import vt.voyager.community_service.application.dto.CommentCheck;
import vt.voyager.community_service.application.dto.CommentDraft;
import vt.voyager.community_service.application.dto.CommentPage;
import vt.voyager.community_service.application.dto.CommentThread;
import vt.voyager.community_service.application.dto.CommentView;
import vt.voyager.community_service.application.dto.SentComment;
import vt.voyager.community_service.application.port.inbound.CommentPort;
import vt.voyager.community_service.application.port.outbound.CommentQueryPort;
import vt.voyager.community_service.domain.aggregate.Comment;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.event.CommentCreated;
import vt.voyager.community_service.domain.event.CommentsDeleted;
import vt.voyager.community_service.domain.exception.CommentLimitException;
import vt.voyager.community_service.domain.exception.CommentUnavailableException;
import vt.voyager.community_service.domain.exception.CommentsClosedException;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.exception.NotCommentAuthorException;
import vt.voyager.community_service.domain.port.ActionQuotaPort;
import vt.voyager.community_service.domain.port.CirclePort;
import vt.voyager.community_service.domain.port.EventPublisherPort;
import vt.voyager.community_service.domain.port.UserDirectoryPort;
import vt.voyager.community_service.domain.repository.CommentRepository;
import vt.voyager.community_service.domain.repository.PostRepository;
import vt.voyager.community_service.domain.value.ActionLimit;
import vt.voyager.community_service.domain.value.Circle;
import vt.voyager.community_service.domain.value.CommentCursor;
import vt.voyager.community_service.domain.value.CommentId;
import vt.voyager.community_service.domain.value.CommentNotices;
import vt.voyager.community_service.domain.value.CommentText;
import vt.voyager.community_service.domain.value.CommentVisibility;
import vt.voyager.community_service.domain.value.CommentWindow;
import vt.voyager.community_service.domain.value.Person;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

@RequiredArgsConstructor
public class CommentUseCase implements CommentPort {
  /** Số lần đọc bù tối đa khi phải bỏ bình luận của người bị khoá. */
  private static final int MAX_ROUNDS = 5;

  private final PostAccessUseCase access;
  private final CommentAccessUseCase commentAccess;
  private final CommentRepository comments;
  private final PostRepository posts;
  private final CommentQueryPort queries;
  private final CirclePort circles;
  private final UserDirectoryPort directory;
  private final ActionQuotaPort quota;
  private final EventPublisherPort events;
  private final Clock clock;

  @Override
  public CommentCheck check(
      UUID me,
      UUID postId,
      UUID clientCommentId,
      UUID replyToId,
      String text,
      UUID attachmentId,
      List<?> mentions) {
    var content = new CommentText(text).value();
    requireNoAttachment(attachmentId);
    requireNoMentions(mentions);
    var writer = new UserId(me);
    // Bình luận đã lưu thì trả lại, không kiểm gì thêm: người viết chỉ mất câu trả lời.
    var stored = comments.findSent(writer, clientCommentId);
    if (stored.isPresent()) {
      return new CommentCheck(stored.get(), null);
    }
    var viewer = access.viewer(writer, false);
    var post = access.requireFull(viewer, postId);
    quota
        .take(ActionLimit.COMMENT, writer, clock.instant())
        .ifPresent(
            retryAt -> {
              throw new CommentLimitException(retryAt);
            });
    return new CommentCheck(null, draft(viewer, post, clientCommentId, replyToId, content));
  }

  /** Hỏi sẵn mọi thứ cần gọi mạng cho việc ghi: ai được báo tuỳ Circle của chính họ. */
  private CommentDraft draft(
      Viewer viewer, Post post, UUID clientCommentId, UUID replyToId, String text) {
    var authorCircle = commentAccess.authorCircle(viewer, post);
    var answered =
        replyToId == null ? null : comments.find(new CommentId(replyToId)).orElse(null);
    UserId rootWriter = null;
    boolean visible = replyToId == null;
    if (answered != null) {
      rootWriter =
          answered.rootId() == null
              ? answered.authorId()
              : comments.find(answered.rootId()).map(Comment::authorId).orElse(null);
      var rule = CommentVisibility.of(viewer, post, authorCircle, false);
      var writers =
          Stream.of(answered.authorId(), rootWriter)
              .filter(it -> it != null && !it.equals(viewer.user()))
              .distinct()
              .toList();
      visible =
          answered.postId().equals(post.id())
              && rootWriter != null
              && rule.shows(answered.authorId(), rootWriter)
              && directory.require(writers).keySet().containsAll(writers);
    }
    // Người được nhắc tên do story nhắc tên đưa vào đây.
    var mentioned = Set.<UserId>of();
    var candidates = new HashSet<>(mentioned);
    candidates.add(post.authorId());
    if (visible && answered != null) {
      candidates.add(rootWriter);
      candidates.add(answered.authorId());
    }
    candidates.remove(viewer.user());
    var theirs = new HashMap<UserId, Circle>();
    candidates.forEach(
        it -> theirs.put(it, it.equals(post.authorId()) ? authorCircle : circles.of(it)));
    return new CommentDraft(
        viewer,
        post.id().value(),
        clientCommentId,
        text,
        answered,
        rootWriter,
        visible,
        authorCircle,
        mentioned,
        theirs,
        directory.require(candidates).keySet());
  }

  @Override
  public SentComment store(CommentDraft draft) {
    // Gửi vừa lúc bài bị thu hẹp, bị tắt bình luận, gốc bị xoá, hay gửi lặp song song: khoá dòng bài
    // rồi mới kiểm lại tất cả.
    var viewer = draft.viewer();
    var post = access.lock(viewer, draft.postId());
    var stored = comments.findSent(viewer.user(), draft.clientCommentId());
    if (stored.isPresent()) {
      return new SentComment(stored.get(), false);
    }
    if (!post.commentsOpen()) {
      throw new CommentsClosedException();
    }
    var answered = draft.answered();
    // Gốc bị xoá thì cả nhánh mất, nên câu được trả lời còn là gốc còn.
    if (!draft.visible() || (answered != null && comments.find(answered.id()).isEmpty())) {
      throw new CommentUnavailableException();
    }
    var id = new CommentId(UUID.randomUUID());
    // Cắt về độ chính xác của database, để lần đọc sau trả đúng giờ này.
    var now = clock.instant().truncatedTo(ChronoUnit.MICROS);
    var comment =
        answered == null
            ? Comment.root(
                id, post.id(), viewer.user(), draft.clientCommentId(), draft.text(), now)
            : Comment.reply(
                id, answered, viewer.user(), draft.clientCommentId(), draft.text(), now);
    comments.add(comment);
    countComments(post, 1);
    countReplies(comment.rootId(), 1);
    var notices =
        CommentNotices.of(
                post,
                viewer,
                draft.authorCircle(),
                draft.rootWriter(),
                answered == null ? null : answered.authorId(),
                draft.mentioned(),
                draft.circles(),
                draft.present())
            .entrySet()
            .stream()
            .map(it -> new CommentCreated.Notice(it.getKey().value(), it.getValue()))
            .toList();
    events.publish(
        new CommentCreated(
            post.id().value(),
            comment.id().value(),
            comment.rootId() == null ? null : comment.rootId().value(),
            viewer.user().value(),
            notices));
    return new SentComment(comment, true);
  }

  @Override
  public CommentView own(Comment comment) {
    var author = comment.authorId();
    var found = directory.find(List.of(author));
    return views(List.of(comment), Map.of(author, found.getOrDefault(author, Person.unknown(author))))
        .getFirst();
  }

  @Override
  public CommentPage roots(
      UUID me, boolean moderator, UUID postId, CommentCursor after, Integer size) {
    var window = CommentWindow.of(after, size);
    var viewer = access.viewer(new UserId(me), moderator);
    var rule = commentAccess.visibility(viewer, access.requireReadable(viewer, postId), true);
    return fill(window, (from, limit) -> queries.roots(postId, rule, from, limit));
  }

  @Override
  public CommentPage replies(
      UUID me, boolean moderator, UUID rootId, CommentCursor after, Integer size) {
    var window = CommentWindow.of(after, size);
    var found =
        commentAccess.requireReadable(access.viewer(new UserId(me), moderator), rootId);
    // Câu trả lời không có nhánh riêng.
    if (found.rows().size() > 1) {
      return new CommentPage(List.of(), null);
    }
    return fill(
        window, (from, limit) -> queries.replies(rootId, found.visibility(), from, limit));
  }

  /** Đọc bù khi bỏ người bị khoá; hết vòng thì trả trang ngắn kèm chỗ đọc tiếp. */
  private CommentPage fill(
      CommentWindow window, BiFunction<CommentCursor, Integer, List<Comment>> read) {
    var kept = new ArrayList<Comment>();
    var people = new HashMap<UserId, Person>();
    var cursor = window.after();
    for (int round = 0; round < MAX_ROUNDS; round++) {
      // Lấy dư một dòng để biết còn nữa hay không.
      var rows = read.apply(cursor, window.size() + 1);
      people.putAll(
          directory.require(rows.stream().map(Comment::authorId).collect(Collectors.toSet())));
      int looked = Math.min(rows.size(), window.size());
      for (int i = 0; i < looked; i++) {
        var row = rows.get(i);
        cursor = new CommentCursor(row.createdAt(), row.id().value());
        if (people.containsKey(row.authorId())) {
          kept.add(row);
          if (kept.size() == window.size()) {
            return new CommentPage(views(kept, people), i < rows.size() - 1 ? cursor : null);
          }
        }
      }
      if (rows.size() <= window.size()) {
        return new CommentPage(views(kept, people), null);
      }
    }
    return new CommentPage(views(kept, people), cursor);
  }

  @Override
  public CommentThread get(UUID me, boolean moderator, UUID commentId) {
    var found =
        commentAccess.requireReadable(access.viewer(new UserId(me), moderator), commentId);
    var views = views(found.rows(), found.people());
    return new CommentThread(views.getFirst(), views.size() > 1 ? views.get(1) : null);
  }

  @Override
  public CommentChange checkEdit(
      UUID me, UUID commentId, String text, UUID attachmentId, List<?> mentions) {
    new CommentText(text);
    requireNoAttachment(attachmentId);
    requireNoMentions(mentions);
    var viewer = access.viewer(new UserId(me), false);
    var target = commentAccess.requireFull(viewer, commentId);
    if (!target.comment().authorId().equals(viewer.user())) {
      throw new NotCommentAuthorException();
    }
    return new CommentChange(viewer, target.post().id().value(), commentId);
  }

  @Override
  public Comment edit(CommentChange change, long version, String text) {
    // Hai máy cùng lưu (lost update), sửa vừa lúc bị tắt bình luận: khoá dòng bài rồi mới đọc.
    var post = commentAccess.lock(change.viewer(), change.postId());
    var comment = stored(change.commentId());
    if (!post.commentsOpen()) {
      throw new CommentsClosedException();
    }
    comment.edit(version, text, clock.instant().truncatedTo(ChronoUnit.MICROS));
    comments.save(comment);
    return comment;
  }

  @Override
  public CommentChange checkRemove(UUID me, UUID commentId) {
    var viewer = access.viewer(new UserId(me), false);
    var target = commentAccess.requireFull(viewer, commentId);
    var id = viewer.user();
    if (!target.comment().authorId().equals(id) && !target.post().authorId().equals(id)) {
      throw new NotCommentAuthorException();
    }
    return new CommentChange(viewer, target.post().id().value(), commentId);
  }

  @Override
  public void remove(CommentChange change) {
    // Người viết và chủ bài cùng xoá, trả lời vừa lúc xoá gốc: khoá dòng bài rồi mới đọc lại.
    var post = commentAccess.lock(change.viewer(), change.postId());
    var comment = stored(change.commentId());
    var ids = comments.remove(comment).stream().map(CommentId::value).toList();
    countReplies(comment.rootId(), -ids.size());
    countComments(post, -ids.size());
    for (int from = 0; from < ids.size(); from += CommentsDeleted.MAX_IDS) {
      events.publish(
          new CommentsDeleted(
              comment.postId().value(),
              ids.subList(from, Math.min(from + CommentsDeleted.MAX_IDS, ids.size()))));
    }
  }

  /** Đọc lại dưới khoá dòng bài. */
  private Comment stored(UUID commentId) {
    return comments.find(new CommentId(commentId)).orElseThrow(CommentUnavailableException::new);
  }

  /** Ghi số đếm trên dòng bài đã khoá. */
  private void countComments(Post post, int change) {
    post.countComments(change);
    posts.saveCounts(post);
  }

  private void countReplies(CommentId rootId, int change) {
    if (rootId != null) {
      // Gốc còn đó: đã kiểm dưới cùng khoá dòng bài.
      var root = comments.find(rootId).orElseThrow();
      root.countReplies(change);
      comments.saveCounts(root);
    }
  }

  @Override
  public Viewer checkCommenting(UUID me, boolean moderator, UUID postId) {
    var viewer = access.viewer(new UserId(me), moderator);
    access.requireReadable(viewer, postId).requireAuthor(viewer.user());
    return viewer;
  }

  @Override
  public void setCommenting(Viewer author, UUID postId, boolean open) {
    // Bình luận lọt vào sau khi đã tắt: cùng khoá dòng bài với việc gửi.
    var post = access.lock(author, postId);
    post.setCommenting(open);
    posts.save(post);
  }

  private static void requireNoAttachment(UUID attachmentId) {
    // Story ảnh trong bình luận thay chỗ này.
    if (attachmentId != null) {
      throw new InvalidFieldException("attachmentId");
    }
  }

  private static void requireNoMentions(List<?> mentions) {
    // Story nhắc tên thay chỗ này.
    if (mentions != null && !mentions.isEmpty()) {
      throw new InvalidFieldException("mentions");
    }
  }

  /** Cảm xúc của mình, ảnh và người được nhắc do story sau điền, mỗi loại một truy vấn cho cả trang. */
  private static List<CommentView> views(List<Comment> rows, Map<UserId, Person> people) {
    return rows.stream()
        .map(it -> new CommentView(it, people.get(it.authorId()), null, null, List.of()))
        .toList();
  }
}
