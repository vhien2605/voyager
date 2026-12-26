package vt.voyager.community_service.application.usecase;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.FeedProfile;
import vt.voyager.community_service.application.dto.Opening;
import vt.voyager.community_service.application.dto.OwnSignals;
import vt.voyager.community_service.application.dto.RankedPosts;
import vt.voyager.community_service.application.dto.RecommendationQuery;
import vt.voyager.community_service.application.port.outbound.BackgroundRankingPort;
import vt.voyager.community_service.application.port.outbound.FeedProfilePort;
import vt.voyager.community_service.application.port.outbound.FeedSignalsPort;
import vt.voyager.community_service.application.port.outbound.PostQueryPort;
import vt.voyager.community_service.application.port.outbound.RankedPostsStorePort;
import vt.voyager.community_service.application.port.outbound.SearchIndexPort;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.exception.DependencyUnavailableException;
import vt.voyager.community_service.domain.exception.SearchUnavailableException;
import vt.voyager.community_service.domain.port.LockedUsersPort;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/**
 * Chụp một lần mở bảng tin: lấy thứ tự đề xuất (đang giữ hoặc hỏi recommend-service), giữ lại những
 * mã xem được. Phần nào hỏng thì làm không có phần đó (N25). Không mở giao dịch.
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
  private final PostAccessUseCase access;
  private final RankedPostsStorePort rankings;
  private final BackgroundRankingPort background;

  /**
   * Những gì đọc mới ở mỗi lần: sở thích, người cần loại, bài đã tương tác.
   *
   * @param known sai khi không hỏi được sở thích: mở như đang tắt (N25) nhưng không giữ lại, để
   *     không đè thứ tự đang có
   */
  private record Audience(
      FeedProfile profile, boolean known, Set<UserId> excluded, Set<UUID> seen) {}

  public Opening open(Viewer viewer) {
    var openedAt = now();
    var audience = audience(viewer, openedAt);
    var ids = recommended(viewer, audience, openedAt);
    return new Opening(
        openedAt,
        viewer.acquaintances(),
        audience.seen(),
        // Danh sách cũ hay mới đều kiểm lại theo quan hệ và quyền của lúc này.
        allowed(viewer, ids, audience.excluded(), audience.seen()),
        audience.profile().personalized());
  }

  private Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.MICROS);
  }

  private Audience audience(Viewer viewer, Instant at) {
    var me = viewer.user();
    var excluded = new HashSet<>(viewer.acquaintances());
    excluded.addAll(viewer.circle().blocked());
    excluded.addAll(locked());
    var asked = profiles.of(me);
    var profile = asked.orElse(FeedProfile.OFF);
    if (!profile.personalized()) {
      return new Audience(FeedProfile.OFF, asked.isPresent(), excluded, Set.of());
    }
    return new Audience(profile, true, excluded, signals.seen(me, at.minus(RECENT)));
  }

  /** Thứ tự đang giữ nếu còn đủ mới, không thì tính ngay (ADR-011). */
  private List<UUID> recommended(Viewer viewer, Audience audience, Instant at) {
    var me = viewer.user();
    var mark = RankedPosts.markOf(audience.profile());
    var kept = rankings.find(me);
    var reusable = kept.filter(it -> it.reusable(mark, at));
    if (reusable.isPresent()) {
      if (reusable.get().aging(at)) {
        background.run(me, () -> refresh(me));
      }
      return reusable.get().ids();
    }
    try {
      return rank(viewer, audience, at, index::recommendations);
    } catch (SearchUnavailableException e) {
      // Không còn gì dùng được thì nửa đề xuất thành bài Công khai mới nhất.
      return kept.filter(it -> it.usableAsFallback(mark, at))
          .map(RankedPosts::ids)
          .orElse(List.of());
    }
  }

  /** Việc nền: đọc lại mọi thứ lúc chạy, để không lưu dưới một dấu đã cũ. */
  private void refresh(UserId me) {
    var at = now();
    var viewer = access.viewer(me, false);
    var audience = audience(viewer, at);
    if (audience.known()) {
      rank(viewer, audience, at, index::recommendationsIfFree);
    }
  }

  /** Hỏi recommend-service rồi giữ câu trả lời, kể cả khi rỗng; hỏi không được thì không giữ. */
  private List<UUID> rank(
      Viewer viewer,
      Audience audience,
      Instant at,
      Function<RecommendationQuery, List<UUID>> ask) {
    var me = viewer.user();
    var profile = audience.profile();
    var mine = profile.personalized() ? signals.mine(me) : OwnSignals.NONE;
    List<UUID> friendPosts =
        profile.personalized()
            ? signals.friendPosts(viewer.circle().friends(), at.minus(RECENT))
            : List.of();

    var query =
        new RecommendationQuery(
            profile.interests(),
            profile.styles(),
            mine.hashtags(),
            mine.authors(),
            friendPosts,
            // Xếp sẵn để hai người loại cùng những ai thì gửi y như nhau.
            audience.excluded().stream()
                .map(UserId::value)
                .sorted()
                .limit(MAX_EXCLUDED)
                .toList(),
            audience.seen().stream().sorted().limit(MAX_EXCLUDED).toList(),
            RECOMMENDED);
    var ids = ask.apply(query);
    if (audience.known()) {
      rankings.save(me, new RankedPosts(ids, at, RankedPosts.markOf(profile)));
    }
    return ids;
  }

  /** Không hỏi được thì không loại trước; bài của người bị khoá vẫn bị bỏ lúc ghép bài. */
  private Set<UserId> locked() {
    try {
      return lockedUsers.locked();
    } catch (DependencyUnavailableException e) {
      return Set.of();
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
