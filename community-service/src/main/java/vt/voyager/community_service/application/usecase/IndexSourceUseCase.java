package vt.voyager.community_service.application.usecase;

import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.HashtagActivity;
import vt.voyager.community_service.application.dto.IndexPage;
import vt.voyager.community_service.application.dto.PostSource;
import vt.voyager.community_service.application.dto.PostSourceRow;
import vt.voyager.community_service.application.port.inbound.IndexSourcePort;
import vt.voyager.community_service.application.port.outbound.IndexSourceQueryPort;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.port.LockedUsersPort;
import vt.voyager.community_service.domain.value.Hashtags;
import vt.voyager.community_service.domain.value.Mentions;

@RequiredArgsConstructor
public class IndexSourceUseCase implements IndexSourcePort {
  private static final int MAX_IDS = 100;
  private static final int MAX_POSTS = 500;
  private static final int MAX_TAGS = 1000;

  private final IndexSourceQueryPort queries;
  private final LockedUsersPort lockedUsers;
  private final Clock clock;

  @Override
  public List<PostSource> posts(List<UUID> ids) {
    if (ids == null
        || ids.isEmpty()
        || ids.size() > MAX_IDS
        || ids.stream().anyMatch(Objects::isNull)) {
      throw new InvalidFieldException("ids");
    }
    return queries.posts(ids).stream().map(IndexSourceUseCase::source).toList();
  }

  @Override
  public IndexPage<PostSource, UUID> postsAfter(UUID after, int limit) {
    if (limit < 1 || limit > MAX_POSTS) {
      throw new InvalidFieldException("limit");
    }
    // Hỏi dư một bài để biết còn nữa không.
    var found = queries.postsAfter(after, limit + 1);
    var items = found.stream().limit(limit).map(IndexSourceUseCase::source).toList();
    return new IndexPage<>(items, found.size() > limit ? items.getLast().id() : null);
  }

  @Override
  public IndexPage<HashtagActivity, String> hashtags(String after, int size) {
    if (size < 1 || size > MAX_TAGS) {
      throw new InvalidFieldException("size");
    }
    var found =
        queries.hashtags(
            after == null ? "" : after, size + 1, lockedUsers.locked(), clock.instant());
    var items = found.stream().limit(size).toList();
    return new IndexPage<>(items, found.size() > size ? items.getLast().tag() : null);
  }

  private static PostSource source(PostSourceRow row) {
    var draft = row.draftVisibility();
    return new PostSource(
        row.id(),
        row.version(),
        row.authorId(),
        row.createdAt(),
        // Mức xem rộng hơn của hai bản (ADR-003); enum xếp từ rộng tới hẹp.
        draft != null && draft.compareTo(row.visibility()) < 0 ? draft : row.visibility(),
        row.published(),
        row.broken(),
        row.shared(),
        row.people(),
        content(row.text()),
        row.draftText() == null ? null : content(row.draftText()));
  }

  private static PostSource.Content content(String text) {
    return new PostSource.Content(Mentions.withoutCodes(text), Hashtags.all(text));
  }
}
