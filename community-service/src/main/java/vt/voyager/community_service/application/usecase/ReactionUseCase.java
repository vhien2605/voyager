package vt.voyager.community_service.application.usecase;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.ReactionDraft;
import vt.voyager.community_service.application.dto.CommentReactionDraft;
import vt.voyager.community_service.application.dto.ReactionPeople;
import vt.voyager.community_service.application.port.inbound.ReactionPort;
import vt.voyager.community_service.application.port.outbound.ReactionQueryPort;
import vt.voyager.community_service.domain.aggregate.Reaction;
import vt.voyager.community_service.domain.aggregate.Comment;
import vt.voyager.community_service.domain.event.PostReactionChanged;
import vt.voyager.community_service.domain.exception.ReactionLimitException;
import vt.voyager.community_service.domain.exception.CommentUnavailableException;
import vt.voyager.community_service.domain.port.ActionQuotaPort;
import vt.voyager.community_service.domain.port.CirclePort;
import vt.voyager.community_service.domain.port.EventPublisherPort;
import vt.voyager.community_service.domain.port.UserDirectoryPort;
import vt.voyager.community_service.domain.repository.PostRepository;
import vt.voyager.community_service.domain.repository.CommentRepository;
import vt.voyager.community_service.domain.repository.ReactionRepository;
import vt.voyager.community_service.domain.value.ActionLimit;
import vt.voyager.community_service.domain.value.ReactionCounts;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.CommentNotices;
import vt.voyager.community_service.domain.value.CommentId;
import vt.voyager.community_service.domain.value.ReactionId;
import vt.voyager.community_service.domain.value.ReactionKind;
import vt.voyager.community_service.application.dto.ReactionState;
import vt.voyager.community_service.application.dto.Reactor;
import vt.voyager.community_service.domain.value.ReactorCursor;
import vt.voyager.community_service.domain.value.ReactorWindow;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

@RequiredArgsConstructor
public class ReactionUseCase implements ReactionPort {
  /** Số lượt đọc tiếp khi người trong trang bị khoá; hết lượt thì trả trang ngắn kèm con trỏ. */
  private static final int READS = 3;

  private final PostAccessUseCase access;
  private final PostRepository posts;
  private final ReactionRepository reactions;
  private final ReactionQueryPort queries;
  private final ActionQuotaPort quota;
  private final EventPublisherPort events;
  private final UserDirectoryPort directory;
  private final Clock clock;
  private final CommentAccessUseCase commentAccess;
  private final CommentRepository comments;
  private final CirclePort circles;

  @Override
  public ReactionDraft check(UUID me, boolean moderator, UUID postId, String kind) {
    var viewer = require(me, moderator, postId);
    var parsed = ReactionKind.parse(kind);
    take(viewer);
    return new ReactionDraft(viewer, postId, parsed);
  }

  @Override
  public ReactionDraft checkRemoval(UUID me, boolean moderator, UUID postId) {
    var viewer = require(me, moderator, postId);
    take(viewer);
    return new ReactionDraft(viewer, postId, null);
  }

  private Viewer require(UUID me, boolean moderator, UUID postId) {
    var viewer = access.viewer(new UserId(me), moderator);
    access.requireFull(viewer, postId);
    return viewer;
  }

  private void take(Viewer viewer) {
    quota
        .take(ActionLimit.REACTION, viewer.user(), clock.instant())
        .ifPresent(
            retryAt -> {
              throw new ReactionLimitException(retryAt);
            });
  }

  @Override
  public ReactionState apply(ReactionDraft draft) {
    var me = draft.viewer().user();
    // Hai cảm xúc của một người, đếm sai (lost update), ghi vào bài vừa thu hẹp mức xem: khoá
    // dòng bài, kiểm lại quyền rồi mới đọc loại cũ (ADR-004).
    var post = access.lock(draft.viewer(), draft.postId());
    var after = draft.kind();
    var before = store(new ReactionId(post.id().value(), me), post.id(), after);
    if (before == after) {
      return new ReactionState(post.reactions(), after);
    }
    var revision = post.countReaction(before, after);
    posts.saveCounts(post);
    // Chuông không hiện loại: chỉ báo khi bắt đầu hoặc thôi bày tỏ. Người đăng luôn xem được
    // bài mình; chặn nhau thì đã không qua được khoá ở trên.
    if ((before == null || after == null) && !post.authorId().equals(me)) {
      events.publish(
          new PostReactionChanged(
              post.id().value(),
              null,
              post.authorId().value(),
              me.value(),
              after != null,
              revision));
    }
    return new ReactionState(post.reactions(), after);
  }

  /** Ghi cảm xúc mới dưới khoá dòng bài; trả loại cũ. */
  private ReactionKind store(ReactionId id, PostId postId, ReactionKind after) {
    var mine = reactions.find(id).orElse(null);
    var before = mine == null ? null : mine.kind();
    if (before == after) {
      return before;
    }
    if (after == null) {
      reactions.remove(id);
    } else if (mine == null) {
      reactions.add(
          Reaction.first(id, postId, after, clock.instant().truncatedTo(ChronoUnit.MICROS)));
    } else {
      mine.change(after);
      reactions.save(mine);
    }
    return before;
  }

  @Override
  public CommentReactionDraft checkComment(
      UUID me, boolean moderator, UUID commentId, String kind) {
    var viewer = access.viewer(new UserId(me), moderator);
    var target = commentAccess.requireFull(viewer, commentId);
    var parsed = ReactionKind.parse(kind);
    take(viewer);
    return draft(viewer, target, parsed);
  }

  @Override
  public CommentReactionDraft checkCommentRemoval(UUID me, boolean moderator, UUID commentId) {
    var viewer = access.viewer(new UserId(me), moderator);
    var target = commentAccess.requireFull(viewer, commentId);
    take(viewer);
    return draft(viewer, target, null);
  }

  /** Hỏi sẵn mọi thứ cần gọi mạng, để trong giao dịch chỉ còn việc ghi. */
  private CommentReactionDraft draft(
      Viewer viewer, CommentAccessUseCase.Interactable target, ReactionKind kind) {
    var comment = target.comment();
    var writer = comment.authorId();
    var rootWriter =
        comment.rootId() == null
            ? null
            : comments.find(comment.rootId()).map(Comment::authorId).orElse(null);
    return new CommentReactionDraft(
        viewer,
        target.post().id().value(),
        comment.id().value(),
        kind,
        commentAccess.authorCircle(viewer, target.post()),
        rootWriter,
        writer.equals(viewer.user()) ? null : circles.of(writer));
  }

  @Override
  public ReactionState applyToComment(CommentReactionDraft draft) {
    var me = draft.viewer().user();
    // Như với bài: khoá dòng bài (không khoá bình luận trước), kiểm lại quyền, rồi mới đọc bình
    // luận, nên không ghi vào bình luận vừa bị xoá và không đếm sai (ADR-004).
    var post = commentAccess.lock(draft.viewer(), draft.postId());
    var comment =
        comments
            .find(new CommentId(draft.commentId()))
            .orElseThrow(CommentUnavailableException::new);
    var after = draft.kind();
    var before = store(new ReactionId(draft.commentId(), me), post.id(), after);
    if (before == after) {
      return new ReactionState(comment.reactions(), after);
    }
    var revision = comment.countReaction(before, after);
    comments.saveCounts(comment);
    var writer = comment.authorId();
    // Bỏ thì không hỏi quyền của người viết: tên đã vào chuông phải rút được, kể cả khi người đó
    // không còn xem được bài (FR-020).
    // Người viết tự bày tỏ thì không báo, và lúc đó không có Circle của người viết để xét.
    if (!writer.equals(me)
        && (after == null
            || before == null
                && CommentNotices.reaches(
                    writer,
                    post,
                    draft.viewer(),
                    draft.authorCircle(),
                    draft.rootWriter(),
                    draft.writerCircle()))) {
      events.publish(
          new PostReactionChanged(
              post.id().value(),
              draft.commentId(),
              writer.value(),
              me.value(),
              after != null,
              revision));
    }
    return new ReactionState(comment.reactions(), after);
  }

  @Override
  public ReactionPeople people(
      UUID me,
      boolean moderator,
      UUID postId,
      String kind,
      ReactorCursor after,
      Integer size) {
    var viewer = access.viewer(new UserId(me), moderator);
    var post = access.requireReadable(viewer, postId);
    return page(viewer, post.id().value(), post.reactions(), kind, after, size);
  }

  @Override
  public ReactionPeople commentPeople(
      UUID me,
      boolean moderator,
      UUID commentId,
      String kind,
      ReactorCursor after,
      Integer size) {
    var viewer = access.viewer(new UserId(me), moderator);
    var comment = commentAccess.requireReadable(viewer, commentId).rows().getFirst();
    return page(viewer, commentId, comment.reactions(), kind, after, size);
  }

  private ReactionPeople page(
      Viewer viewer,
      UUID targetId,
      ReactionCounts counts,
      String kind,
      ReactorCursor after,
      Integer size) {
    var only = kind == null ? null : ReactionKind.parse(kind);
    var window = ReactorWindow.of(after, size);
    var items = new ArrayList<ReactionPeople.Item>();
    var last = window.after();
    for (int read = 0; read < READS; read++) {
      var rows =
          queries.newest(
              targetId, only, viewer.circle().blocked(), last, window.size() + 1);
      var people =
          directory.require(rows.stream().map(Reactor::user).collect(Collectors.toSet()));
      for (var row : rows) {
        if (items.size() == window.size()) {
          return new ReactionPeople(counts, items, last);
        }
        last = new ReactorCursor(row.at(), row.user());
        var person = people.get(row.user());
        if (person != null) {
          items.add(new ReactionPeople.Item(person, row.kind()));
        }
      }
      if (rows.size() <= window.size()) {
        return new ReactionPeople(counts, items, null);
      }
    }
    return new ReactionPeople(counts, items, last);
  }
}
