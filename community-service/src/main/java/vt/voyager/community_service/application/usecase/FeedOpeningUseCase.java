package vt.voyager.community_service.application.usecase;

import java.time.Clock;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.FeedProfile;
import vt.voyager.community_service.application.dto.Opening;
import vt.voyager.community_service.application.dto.OwnSignals;
import vt.voyager.community_service.application.dto.RecommendationQuery;
import vt.voyager.community_service.application.port.outbound.FeedProfilePort;
import vt.voyager.community_service.application.port.outbound.FeedSignalsPort;
import vt.voyager.community_service.application.port.outbound.PostQueryPort;
import vt.voyager.community_service.application.port.outbound.SearchIndexPort;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.exception.DependencyUnavailableException;
import vt.voyager.community_service.domain.exception.SearchUnavailableException;
import vt.voyager.community_service.domain.port.LockedUsersPort;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/**
 * Chụp một lần mở bảng tin: gom tín hiệu, hỏi recommend-service, giữ lại những mã xem được. Phần
 * nào hỏng thì làm không có phần đó (N25). Chỉ đọc, không mở giao dịch.
 */
@RequiredArgsConstructor
public class FeedOpeningUseCase {
  /** Mốc "trong 30 ngày" của N2 và N4. */
  static final Duration RECENT = Duration.ofDays(30);

  private static final int RECOMMENDED = 500;
  /** recommend-service nhận nhiều nhất từng này mã cần loại; phần dư được lọc khi nhận về. */
  private static final int MAX_EXCLUDED = 10_000;

  private final FeedProfilePort profiles;
  private final FeedSignalsPort signals;
  private final SearchIndexPort index;
  private final LockedUsersPort lockedUsers;
  private final PostQueryPort posts;
  private final Clock clock;

  public Opening open(Viewer viewer) {
    var me = viewer.user();
    var openedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
    var since = openedAt.minus(RECENT);
    var acquaintances = viewer.acquaintances();
    var excluded = new HashSet<>(acquaintances);
    excluded.addAll(viewer.circle().blocked());
    excluded.addAll(locked());

    var profile = profiles.of(me);
    boolean personalized = profile.personalized();
    if (!personalized) {
      profile = FeedProfile.OFF;
    }
    var mine = personalized ? signals.mine(me) : OwnSignals.NONE;
    Set<UUID> seen = personalized ? signals.seen(me, since) : Set.of();
    List<UUID> friendPosts =
        personalized ? signals.friendPosts(viewer.circle().friends(), since) : List.of();

    var query =
        new RecommendationQuery(
            profile.interests(),
            profile.styles(),
            mine.hashtags(),
            mine.authors(),
            friendPosts,
            // Xếp sẵn để hai người loại cùng những ai thì gửi y như nhau.
            excluded.stream().map(UserId::value).sorted().limit(MAX_EXCLUDED).toList(),
            seen.stream().sorted().limit(MAX_EXCLUDED).toList(),
            RECOMMENDED);
    return new Opening(
        openedAt,
        acquaintances,
        seen,
        allowed(viewer, ask(query), excluded, seen),
        personalized);
  }

  /** Không hỏi được thì không loại trước; bài của người bị khoá vẫn bị bỏ lúc ghép bài. */
  private Set<UserId> locked() {
    try {
      return lockedUsers.locked();
    } catch (DependencyUnavailableException e) {
      return Set.of();
    }
  }

  private List<UUID> ask(RecommendationQuery query) {
    try {
      return index.recommendations(query);
    } catch (SearchUnavailableException e) {
      // Nửa đề xuất thành bài Công khai mới nhất.
      return List.of();
    }
  }

  private List<UUID> allowed(
      Viewer viewer, List<UUID> ids, Set<UserId> excluded, Set<UUID> seen) {
    if (ids.isEmpty()) {
      return List.of();
    }
    var visible =
        posts.findVisible(viewer, ids).stream()
            .filter(it -> !excluded.contains(it.authorId()))
            .map(Post::id)
            .map(it -> it.value())
            .collect(Collectors.toSet());
    return ids.stream().filter(it -> visible.contains(it) && !seen.contains(it)).distinct().toList();
  }
}
