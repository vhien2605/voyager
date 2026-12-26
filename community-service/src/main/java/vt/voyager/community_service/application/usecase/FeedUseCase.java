package vt.voyager.community_service.application.usecase;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.FeedPage;
import vt.voyager.community_service.application.dto.FeedSlice;
import vt.voyager.community_service.application.dto.Opening;
import vt.voyager.community_service.application.dto.PostPage;
import vt.voyager.community_service.application.port.inbound.FeedPort;
import vt.voyager.community_service.application.port.outbound.FeedQueryPort;
import vt.voyager.community_service.application.port.outbound.OpeningStorePort;
import vt.voyager.community_service.application.port.outbound.PostQueryPort;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.exception.FeedExpiredException;
import vt.voyager.community_service.domain.exception.PostUnavailableException;
import vt.voyager.community_service.domain.port.UserDirectoryPort;
import vt.voyager.community_service.domain.value.FeedCursor;
import vt.voyager.community_service.domain.value.FeedMix;
import vt.voyager.community_service.domain.value.PostPageSize;
import vt.voyager.community_service.domain.value.PostPosition;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/** Bảng tin trộn (ADR-006) và bài của một người. Chỉ đọc, không mở giao dịch. */
@RequiredArgsConstructor
public class FeedUseCase implements FeedPort {
  /**
   * Từ số người này trở xuống thì hỏi thẳng từng người, không lọc trong các bài mới nhất trước. Đo
   * 2026-12-25 trên 200.000 bài của 10.000 người, trang 10 bài, trung vị (bước 1 / bước 2): 10 người
   * 1,9 / 0,9 ms (bước 1 chỉ được 1 bài); 30 người 1,4 / 1,4 ms (3 bài); 60 người 1,6 / 2,4 ms (đủ
   * trang); 100 người 2,2 / 2,7 ms; 1.500 người 2,1 / 21 ms.
   */
  private static final int FEW_AUTHORS = 50;

  /** Bù cho bài bị bỏ vì người đăng bị khoá: nhiều nhất từng này lượt đọc cho một trang. */
  private static final int MAX_ROUNDS = 5;

  private final PostAccessUseCase access;
  private final PostListUseCase pages;
  private final PostViewUseCase views;
  private final FeedQueryPort lists;
  private final PostQueryPort posts;
  private final UserDirectoryPort directory;
  private final FeedOpeningUseCase opener;
  private final OpeningStorePort openings;

  /** Một bài của một dòng và chỗ đọc của dòng đó sau bài này. */
  private record Next(Post post, int step, PostPosition position) {}

  /** Lần đọc của một lần mở: bản chụp và chỗ bắt đầu. */
  private record Reading(Opening opening, FeedCursor from) {}

  @Override
  public FeedPage feed(UUID me, FeedCursor cursor, Integer size) {
    int count = PostPageSize.of(size);
    var viewer = access.viewer(new UserId(me), false);
    var circle = viewer.circle();
    boolean emptyCircle = circle.friends().isEmpty() && circle.following().isEmpty();
    var reading = cursor == null ? open(viewer) : resume(viewer, cursor);
    var opening = reading.opening();
    var place = reading.from();
    var acquaintances = viewer.acquaintances();

    var items = new ArrayList<FeedPage.Item>();
    for (int round = 0; round < MAX_ROUNDS && items.size() < count; round++) {
      int wanted = count - items.size();
      // Mỗi dòng hỏi dư một bài để biết còn nữa không.
      var known = acquaintanceLine(viewer, opening, place, wanted + 1);
      var recommended = recommendedLine(viewer, opening, place, wanted + 1);
      var mix = FeedMix.of(known, recommended, place.acquaintanceTurn(), wanted);
      place = after(place, known, recommended, mix);
      for (var view : views.of(viewer, mix.items().stream().map(Next::post).toList())) {
        boolean followable = !acquaintances.contains(view.post().authorId());
        items.add(new FeedPage.Item(view, followable));
      }
      if (mix.fromAcquaintances() == known.size() && mix.fromRecommended() == recommended.size()) {
        return new FeedPage(items, null, emptyCircle);
      }
    }
    return new FeedPage(items, place, emptyCircle);
  }

  private Reading open(Viewer viewer) {
    if (openings.available(viewer.user())) {
      var opening = opener.open(viewer);
      var id = openings.save(viewer.user(), opening);
      if (id.isPresent()) {
        return new Reading(opening, FeedCursor.start(id.get()));
      }
    }
    return new Reading(Opening.unranked(viewer.acquaintances()), FeedCursor.start(null));
  }

  private Reading resume(Viewer viewer, FeedCursor cursor) {
    var opening =
        cursor.opening() == null
            ? Opening.unranked(viewer.acquaintances())
            : openings
                .read(viewer.user(), cursor.opening())
                .orElseThrow(FeedExpiredException::new);
    return new Reading(opening, cursor);
  }

  /** Dòng người quen: các nhóm của N2 nối nhau, mỗi nhóm mới nhất trước. */
  private List<Next> acquaintanceLine(Viewer viewer, Opening opening, FeedCursor from, int limit) {
    var groups = groups(viewer, opening);
    var found = new ArrayList<Next>();
    for (int group = from.group(); group < groups.size() && found.size() < limit; group++) {
      var after = group == from.group() ? from.acquaintance() : null;
      for (var post : groups.get(group).apply(after, limit - found.size())) {
        found.add(new Next(post, group, position(post)));
      }
    }
    return found;
  }

  private List<BiFunction<PostPosition, Integer, List<Post>>> groups(
      Viewer viewer, Opening opening) {
    var people = opening.acquaintances();
    var openedAt = opening.openedAt();
    if (!opening.personalized()) {
      return List.of(newest(viewer, people, new FeedSlice(openedAt, null, Set.of())));
    }
    var month = openedAt.minus(FeedOpeningUseCase.RECENT);
    var seen = opening.seen();
    BiFunction<PostPosition, Integer, List<Post>> interacted =
        (after, limit) ->
            seen.isEmpty()
                ? List.of()
                : lists.byIds(
                    viewer,
                    people,
                    seen,
                    new FeedSlice(openedAt, month, Set.of()),
                    after,
                    limit);
    return List.of(
        newest(viewer, people, new FeedSlice(openedAt, month, seen)),
        interacted,
        newest(viewer, people, new FeedSlice(month, null, Set.of())));
  }

  private BiFunction<PostPosition, Integer, List<Post>> newest(
      Viewer viewer, Set<UserId> authors, FeedSlice slice) {
    return (after, limit) -> {
      if (authors.size() > FEW_AUTHORS) {
        var recent = lists.amongNewest(viewer, authors, slice, after, limit);
        if (recent.size() == limit) {
          return recent;
        }
      }
      return lists.byAuthors(viewer, authors, slice, after, limit);
    };
  }

  /**
   * Dòng đề xuất: danh sách đã chụp theo đúng thứ tự, rồi mọi bài còn lại của người không phải
   * người quen lúc mở. Chỗ đọc trong danh sách là số mã, nên bài mất quyền xem không làm lệch.
   */
  private List<Next> recommendedLine(Viewer viewer, Opening opening, FeedCursor from, int limit) {
    var listed = opening.recommended();
    var found = new ArrayList<Next>();
    int index = from.listed();
    while (index < listed.size() && found.size() < limit) {
      var chunk = listed.subList(index, Math.min(index + limit, listed.size()));
      var visible =
          posts.findVisible(viewer, chunk).stream()
              .collect(Collectors.toMap(it -> it.id().value(), Function.identity()));
      for (var id : chunk) {
        index++;
        var post = visible.get(id);
        if (post != null) {
          found.add(new Next(post, index, from.rest()));
          if (found.size() == limit) {
            break;
          }
        }
      }
    }
    if (found.size() < limit) {
      var slice = new FeedSlice(opening.openedAt(), null, listed);
      for (var post :
          lists.fromOthers(
              viewer, opening.acquaintances(), slice, from.rest(), limit - found.size())) {
        found.add(new Next(post, listed.size(), position(post)));
      }
    }
    return found;
  }

  private static FeedCursor after(
      FeedCursor from, List<Next> known, List<Next> recommended, FeedMix<Next> mix) {
    var last =
        mix.fromAcquaintances() == 0 ? null : known.get(mix.fromAcquaintances() - 1);
    var other =
        mix.fromRecommended() == 0 ? null : recommended.get(mix.fromRecommended() - 1);
    return new FeedCursor(
        from.opening(),
        last == null ? from.group() : last.step(),
        last == null ? from.acquaintance() : last.position(),
        other == null ? from.listed() : other.step(),
        other == null ? from.rest() : other.position(),
        mix.acquaintanceTurn());
  }

  private static PostPosition position(Post post) {
    return new PostPosition(post.createdAt(), post.id().value());
  }

  @Override
  public PostPage ofAuthor(UUID me, UUID authorId, PostPosition after, Integer size) {
    int count = PostPageSize.of(size);
    var viewer = access.viewer(new UserId(me), false);
    var author = new UserId(authorId);
    // Đang chặn nhau, bị khoá, không tồn tại: trả lời như nhau.
    if (!author.equals(viewer.user())
        && (viewer.circle().blocked().contains(author)
            || !directory.require(List.of(author)).containsKey(author))) {
      throw new PostUnavailableException();
    }
    return pages.page(
        viewer,
        after,
        count,
        (position, limit) -> lists.byAuthors(viewer, Set.of(author), FeedSlice.ALL, position, limit));
  }
}
