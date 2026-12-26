package vt.voyager.recommend_service.application.usecase;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import vt.voyager.recommend_service.application.dto.TagCount;
import vt.voyager.recommend_service.application.port.inbound.HashtagPort;
import vt.voyager.recommend_service.application.port.outbound.HashtagIndexPort;
import vt.voyager.recommend_service.application.port.outbound.HashtagMatchPort;
import vt.voyager.recommend_service.application.port.outbound.PostSourcePort;
import vt.voyager.recommend_service.domain.repository.HashtagCopyRepository;

public class HashtagUseCase implements HashtagPort {
  private static final int PAGE = 250;

  private final PostSourcePort source;
  private final HashtagCopyRepository copies;
  private final HashtagIndexPort index;
  private final HashtagMatchPort matches;
  private final Clock clock;
  private final Duration every;
  private Instant lastPass;

  public HashtagUseCase(
      PostSourcePort source,
      HashtagCopyRepository copies,
      HashtagIndexPort index,
      HashtagMatchPort matches,
      Clock clock,
      Duration every) {
    this.source = source;
    this.copies = copies;
    this.index = index;
    this.matches = matches;
    this.clock = clock;
    this.every = every;
  }

  @Override
  public List<TagCount> suggest(String prefix, List<String> excludedTags, int size) {
    return matches.startingWith(prefix, excludedTags, size);
  }

  @Override
  public List<TagCount> trending(List<String> excludedTags, int minPeople, int size) {
    return matches.trending(excludedTags, minPeople, size);
  }

  @Override
  public synchronized void sync() {
    Instant began = clock.instant();
    if (index.ready() && lastPass != null && began.isBefore(lastPass.plus(every))) {
      return;
    }
    index.prepare();
    String after = null;
    do {
      var page = source.activity(after, PAGE);
      copies.saveAll(page.items());
      after = page.next();
    } while (after != null);
    // Chỉ xoá khi mọi trang đã đọc được: lượt hỏng không làm mất thẻ nào.
    copies.removeWrittenBefore(began);
    index.publish();
    lastPass = began;
  }
}
