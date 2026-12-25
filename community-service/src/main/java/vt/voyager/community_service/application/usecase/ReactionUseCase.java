package vt.voyager.community_service.application.usecase;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.ReactionDraft;
import vt.voyager.community_service.application.dto.ReactionPeople;
import vt.voyager.community_service.application.port.inbound.ReactionPort;
import vt.voyager.community_service.application.port.outbound.ReactionQueryPort;
import vt.voyager.community_service.domain.aggregate.Reaction;
import vt.voyager.community_service.domain.event.PostReactionChanged;
import vt.voyager.community_service.domain.exception.ReactionLimitException;
import vt.voyager.community_service.domain.port.ActionQuotaPort;
import vt.voyager.community_service.domain.port.EventPublisherPort;
import vt.voyager.community_service.domain.port.UserDirectoryPort;
import vt.voyager.community_service.domain.repository.PostRepository;
import vt.voyager.community_service.domain.repository.ReactionRepository;
import vt.voyager.community_service.domain.value.ActionLimit;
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
    var id = new ReactionId(post.id().value(), me);
    var mine = reactions.find(id).orElse(null);
    var before = mine == null ? null : mine.kind();
    var after = draft.kind();
    if (before == after) {
      return new ReactionState(post.reactions(), after);
    }
    if (after == null) {
      reactions.remove(id);
    } else if (mine == null) {
      reactions.add(
          Reaction.first(id, post.id(), after, clock.instant().truncatedTo(ChronoUnit.MICROS)));
    } else {
      mine.change(after);
      reactions.save(mine);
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
    var only = kind == null ? null : ReactionKind.parse(kind);
    var window = ReactorWindow.of(after, size);
    var items = new ArrayList<ReactionPeople.Item>();
    var last = window.after();
    for (int read = 0; read < READS; read++) {
      var rows =
          queries.newest(
              post.id().value(), only, viewer.circle().blocked(), last, window.size() + 1);
      var people =
          directory.require(rows.stream().map(Reactor::user).collect(Collectors.toSet()));
      for (var row : rows) {
        if (items.size() == window.size()) {
          return new ReactionPeople(post.reactions(), items, last);
        }
        last = new ReactorCursor(row.at(), row.user());
        var person = people.get(row.user());
        if (person != null) {
          items.add(new ReactionPeople.Item(person, row.kind()));
        }
      }
      if (rows.size() <= window.size()) {
        return new ReactionPeople(post.reactions(), items, null);
      }
    }
    return new ReactionPeople(post.reactions(), items, last);
  }
}
