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
import vt.voyager.community_service.application.dto.CommentRewrite;
import vt.voyager.community_service.application.dto.CommentThread;
import vt.voyager.community_service.application.dto.CommentView;
import vt.voyager.community_service.application.dto.MentionInput;
import vt.voyager.community_service.application.dto.SentComment;
import vt.voyager.community_service.application.port.inbound.CommentPort;
import vt.voyager.community_service.application.port.outbound.CommentQueryPort;
import vt.voyager.community_service.application.port.outbound.ReactionQueryPort;
import vt.voyager.community_service.domain.aggregate.Comment;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.event.CommentCreated;
import vt.voyager.community_service.domain.event.PostMentioned;
import vt.voyager.community_service.domain.exception.CommentLimitException;
import vt.voyager.community_service.domain.exception.CommentUnavailableException;
import vt.voyager.community_service.domain.exception.CommentsClosedException;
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
import vt.voyager.community_service.domain.value.MarkedText;
import vt.voyager.community_service.domain.value.Mention;
import vt.voyager.community_service.domain.value.Person;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;
import vt.voyager.community_service.application.dto.AttachmentView;
import vt.voyager.community_service.domain.value.AttachmentStatus;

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
  private final MentionUseCase mentionRules;
  private final CommentersUseCase commenters;
  private final PostFilesUseCase files;
  private final CommentRemovalUseCase removal;
  private final ReactionQueryPort reactionStore;

  @Override
  public CommentCheck check(
      UUID me,
      UUID postId,
      UUID clientCommentId,
      UUID replyToId,
      String text,
      UUID attachmentId,
      List<MentionInput> mentions) {
    var writer = new UserId(me);
    // Bình luận đã lưu thì trả lại, không kiểm gì thêm: người viết chỉ mất câu trả lời.
    var stored = comments.findSent(writer, clientCommentId);
    if (stored.isPresent()) {
      return new CommentCheck(access.viewer(writer, false), stored.get(), null);
    }
    var viewer = access.viewer(writer, false);
    var post = access.requireFull(viewer, postId);
    var authorCircle = commentAccess.authorCircle(viewer, post);
    var marked =
        marked(viewer, post, authorCircle, List.of(), text, mentions, attachmentId != null);
    files.preparePicture(writer, attachmentId);
    quota
        .take(ActionLimit.COMMENT, writer, clock.instant())
        .ifPresent(
            retryAt -> {
              throw new CommentLimitException(retryAt);
            });
    return new CommentCheck(
        viewer, null, draft(
            viewer, post, authorCircle, clientCommentId, replyToId, marked, attachmentId));
  }

  /** Xét người được nhắc rồi mới đếm chữ: mỗi người được nhắc tính là một ký tự. */
  private MarkedText marked(
      Viewer writer,
      Post post,
      Circle authorCircle,
      List<Mention> saved,
      String text,
      List<MentionInput> requested,
      boolean withPicture) {
    var inThePost = new HashSet<>(commenters.among(writer, post, authorCircle, requested));
    inThePost.add(post.authorId());
    var marked = mentionRules.prepare(writer, text, saved, requested, inThePost);
    var body = marked.body(CommentText.bodyOf(marked.counted(), withPicture));
    return new MarkedText(body, marked.counted(), marked.mentions(), marked.added());
  }

  /** Hỏi sẵn mọi thứ cần gọi mạng cho việc ghi: ai được báo tuỳ Circle của chính họ. */
  private CommentDraft draft(
      Viewer viewer,
      Post post,
      Circle authorCircle,
      UUID clientCommentId,
      UUID replyToId,
      MarkedText marked,
      UUID attachmentId) {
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
    var mentioned = marked.added();
    var candidates = new HashSet<>(mentioned);
    candidates.add(post.authorId());
    if (visible && answered != null) {
      candidates.add(rootWriter);
      candidates.add(answered.authorId());
    }
    candidates.remove(viewer.user());
    var theirs = circlesOf(candidates, post, authorCircle);
    return new CommentDraft(
        viewer,
        post.id().value(),
        clientCommentId,
        marked.text(),
        answered,
        rootWriter,
        visible,
        authorCircle,
        marked.mentions(),
        mentioned,
        theirs,
        directory.require(candidates).keySet(),
        attachmentId);
  }

  private Map<UserId, Circle> circlesOf(Set<UserId> people, Post post, Circle authorCircle) {
    var found = new HashMap<UserId, Circle>();
    people.forEach(
        it -> found.put(it, it.equals(post.authorId()) ? authorCircle : circles.of(it)));
    return found;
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
    comments.saveMentions(comment, draft.mentions());
    files.savePicture(post.id(), comment.id(), viewer.user(), draft.attachmentId());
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
  public CommentView own(Viewer viewer, Comment comment) {
    var author = comment.authorId();
    var found = directory.find(List.of(author));
    var people = Map.of(author, found.getOrDefault(author, Person.unknown(author)));
    return views(viewer, List.of(comment), people).getFirst();
  }

  @Override
  public CommentPage roots(
      UUID me, boolean moderator, UUID postId, CommentCursor after, Integer size) {
    var window = CommentWindow.of(after, size);
    var viewer = access.viewer(new UserId(me), moderator);
    var rule = commentAccess.visibility(viewer, access.requireReadable(viewer, postId), true);
    return fill(viewer, window, (from, limit) -> queries.roots(postId, rule, from, limit));
  }

  @Override
  public CommentPage replies(
      UUID me, boolean moderator, UUID rootId, CommentCursor after, Integer size) {
    var window = CommentWindow.of(after, size);
    var viewer = access.viewer(new UserId(me), moderator);
    var found = commentAccess.requireReadable(viewer, rootId);
    // Câu trả lời không có nhánh riêng.
    if (found.rows().size() > 1) {
      return new CommentPage(List.of(), null);
    }
    return fill(
        viewer, window, (from, limit) -> queries.replies(rootId, found.visibility(), from, limit));
  }

  /** Đọc bù khi bỏ người bị khoá; hết vòng thì trả trang ngắn kèm chỗ đọc tiếp. */
  private CommentPage fill(
      Viewer viewer,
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
            return new CommentPage(views(viewer, kept, people), i < rows.size() - 1 ? cursor : null);
          }
        }
      }
      if (rows.size() <= window.size()) {
        return new CommentPage(views(viewer, kept, people), null);
      }
    }
    return new CommentPage(views(viewer, kept, people), cursor);
  }

  @Override
  public CommentThread get(UUID me, boolean moderator, UUID commentId) {
    var viewer = access.viewer(new UserId(me), moderator);
    var found = commentAccess.requireReadable(viewer, commentId);
    var views = views(viewer, found.rows(), found.people());
    return new CommentThread(views.getFirst(), views.size() > 1 ? views.get(1) : null);
  }

  @Override
  public CommentChange checkEdit(
      UUID me, UUID commentId, String text, UUID attachmentId, List<MentionInput> mentions) {
    var viewer = access.viewer(new UserId(me), false);
    var target = commentAccess.requireFull(viewer, commentId);
    if (!target.comment().authorId().equals(viewer.user())) {
      throw new NotCommentAuthorException();
    }
    var post = target.post();
    var comment = target.comment();
    var authorCircle = commentAccess.authorCircle(viewer, post);
    var saved = comments.mentionsOf(comment.id());
    var marked =
        marked(viewer, post, authorCircle, saved, text, mentions, attachmentId != null);
    files.preparePicture(viewer.user(), attachmentId);
    var rootWriter =
        comment.rootId() == null
            ? null
            : comments.find(comment.rootId()).map(Comment::authorId).orElse(null);
    var rewrite =
        new CommentRewrite(
            marked,
            authorCircle,
            rootWriter,
            circlesOf(marked.added(), post, authorCircle),
            directory.require(marked.added()).keySet(),
            attachmentId);
    return new CommentChange(viewer, post.id().value(), commentId, rewrite);
  }

  @Override
  public Comment edit(CommentChange change, long version) {
    // Hai máy cùng lưu (lost update), sửa vừa lúc bị tắt bình luận: khoá dòng bài rồi mới đọc.
    var post = commentAccess.lock(change.viewer(), change.postId());
    var comment = stored(change.commentId());
    if (!post.commentsOpen()) {
      throw new CommentsClosedException();
    }
    comment.requireVersion(version);
    var rewrite = change.rewrite();
    var pictureChanged =
        files.savePicture(
            post.id(), comment.id(), change.viewer().user(), rewrite.attachmentId());
    comment.edit(
        version,
        rewrite.marked().text(),
        pictureChanged,
        clock.instant().truncatedTo(ChronoUnit.MICROS));
    comments.save(comment);
    comments.saveMentions(comment, rewrite.marked().mentions());
    announceMentions(change, post, comment);
    return comment;
  }

  private void announceMentions(CommentChange change, Post post, Comment comment) {
    var rewrite = change.rewrite();
    var actor = change.viewer();
    var told =
        CommentNotices.mentioned(
            post,
            actor,
            rewrite.authorCircle(),
            rewrite.rootWriter(),
            rewrite.marked().added(),
            rewrite.circles(),
            rewrite.present());
    if (!told.isEmpty()) {
      events.publish(
          new PostMentioned(
              post.id().value(),
              comment.id().value(),
              actor.user().value(),
              told.stream().map(UserId::value).toList()));
    }
  }

  @Override
  public CommentChange checkRemove(UUID me, UUID commentId) {
    var viewer = access.viewer(new UserId(me), false);
    var target = commentAccess.requireFull(viewer, commentId);
    var id = viewer.user();
    if (!target.comment().authorId().equals(id) && !target.post().authorId().equals(id)) {
      throw new NotCommentAuthorException();
    }
    return new CommentChange(viewer, target.post().id().value(), commentId, null);
  }

  @Override
  public void remove(CommentChange change) {
    // Người viết và chủ bài cùng xoá, trả lời vừa lúc xoá gốc: khoá dòng bài rồi mới đọc lại.
    var post = commentAccess.lock(change.viewer(), change.postId());
    removal.remove(post, stored(change.commentId()));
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

  /** Cảm xúc của mình, ảnh và người được nhắc: mỗi loại hỏi một lần cho cả trang. */
  private List<CommentView> views(
      Viewer viewer, List<Comment> rows, Map<UserId, Person> people) {
    var ids = rows.stream().map(it -> it.id().value()).toList();
    var mentions = mentionRules.views(viewer, queries.mentions(ids));
    var pictures = pictures(viewer, rows, ids);
    var mine = reactionStore.kindsOf(viewer.user(), ids);
    return rows.stream()
        .map(
            it ->
                new CommentView(
                    it,
                    people.get(it.authorId()),
                    mine.get(it.id().value()),
                    pictures.get(it.id().value()),
                    mentions.getOrDefault(it.id().value(), List.of())))
        .toList();
  }

  /** Ảnh hỏng chỉ người viết thấy. */
  private Map<UUID, AttachmentView> pictures(Viewer viewer, List<Comment> rows, List<UUID> ids) {
    if (ids.isEmpty()) {
      return Map.of();
    }
    var found = new HashMap<>(queries.pictures(ids));
    for (var row : rows) {
      if (!row.authorId().equals(viewer.user())) {
        found.computeIfPresent(
            row.id().value(),
            (id, file) -> file.status() == AttachmentStatus.FAILED ? null : file);
      }
    }
    return found;
  }
}
