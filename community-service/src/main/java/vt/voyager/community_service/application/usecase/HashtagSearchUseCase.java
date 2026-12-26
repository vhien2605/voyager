package vt.voyager.community_service.application.usecase;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.HashtagCount;
import vt.voyager.community_service.application.port.inbound.HashtagSearchPort;
import vt.voyager.community_service.application.port.outbound.SearchIndexPort;
import vt.voyager.community_service.application.port.outbound.SearchReadPort;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.exception.SuggestLimitException;
import vt.voyager.community_service.domain.port.ActionQuotaPort;
import vt.voyager.community_service.domain.port.LockedUsersPort;
import vt.voyager.community_service.domain.repository.HashtagModerationRepository;
import vt.voyager.community_service.domain.value.ActionLimit;
import vt.voyager.community_service.domain.value.Hashtags;
import vt.voyager.community_service.domain.value.UserId;

/** Gợi ý hashtag và hộp thịnh hành (ADR-008). Chỉ đọc, không mở giao dịch. */
@RequiredArgsConstructor
public class HashtagSearchUseCase implements HashtagSearchPort {
  private static final int MAX_TYPED = 100;
  private static final int MAX_SUGGESTIONS = 50;
  private static final int TRENDING = 5;
  private static final int MIN_PEOPLE = 3;

  private final SearchIndexPort index;
  private final SearchReadPort read;
  private final HashtagModerationRepository moderations;
  private final LockedUsersPort lockedUsers;
  private final ActionQuotaPort quota;
  private final Clock clock;

  @Override
  public List<HashtagCount> suggest(UUID me, String q, Integer limit) {
    quota
        .take(ActionLimit.SUGGEST, new UserId(me), clock.instant())
        .ifPresent(
            retryAt -> {
              throw new SuggestLimitException(retryAt);
            });
    var typed = q == null ? "" : q.strip();
    if (typed.isEmpty() || typed.codePointCount(0, typed.length()) > MAX_TYPED) {
      throw new InvalidFieldException("q");
    }
    if (limit == null || limit < 1 || limit > MAX_SUGGESTIONS) {
      throw new InvalidFieldException("limit");
    }
    var prefix = Hashtags.prefix(typed);
    if (prefix.isEmpty()) {
      return List.of();
    }
    // Hỏi dư để bỏ thẻ không còn bài Công khai mà danh sách vẫn đầy.
    return live(index.hashtags(prefix.get(), moderations.hiddenTags(), 2 * limit), limit);
  }

  @Override
  public List<HashtagCount> trending() {
    return live(
        index.trending(moderations.hiddenTags(), MIN_PEOPLE, 2 * TRENDING), TRENDING);
  }

  /** Chỉ mục có thể chậm: thẻ của bài vừa thôi công khai không được lộ (N20). */
  private List<HashtagCount> live(List<HashtagCount> found, int limit) {
    if (found.isEmpty()) {
      return found;
    }
    var alive =
        read.livePublic(found.stream().map(HashtagCount::tag).toList(), lockedUsers.locked());
    return found.stream().filter(it -> alive.contains(it.tag())).limit(limit).toList();
  }
}
