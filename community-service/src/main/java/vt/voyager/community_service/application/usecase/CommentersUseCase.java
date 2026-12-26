package vt.voyager.community_service.application.usecase;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.CommentWriter;
import vt.voyager.community_service.application.dto.MentionInput;
import vt.voyager.community_service.application.port.outbound.CommentQueryPort;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.port.UserDirectoryPort;
import vt.voyager.community_service.domain.value.Circle;
import vt.voyager.community_service.domain.value.CommentVisibility;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/** Người có bình luận đang hiện với một người ở một bài. Gọi ngoài giao dịch. */
@RequiredArgsConstructor
public class CommentersUseCase {
  private final CommentQueryPort queries;
  private final UserDirectoryPort directory;

  /** Trong {@code limit} bình luận mới nhất, theo người bình luận gần nhất trước; bỏ người bị khoá. */
  public Set<UserId> recent(Viewer viewer, Post post, Circle authorCircle, int limit) {
    return present(viewer, post, authorCircle, null, limit);
  }

  /** Những người được hỏi đã có bình luận đang hiện. */
  public Set<UserId> among(
      Viewer viewer, Post post, Circle authorCircle, Collection<MentionInput> asked) {
    var ids =
        asked == null
            ? Set.<UUID>of()
            : asked.stream()
                .filter(Objects::nonNull)
                .map(MentionInput::userId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    return ids.isEmpty()
        ? Set.of()
        : present(viewer, post, authorCircle, ids, Integer.MAX_VALUE);
  }

  private Set<UserId> present(
      Viewer viewer, Post post, Circle authorCircle, Set<UUID> only, int limit) {
    var rows =
        queries.writers(
            post.id().value(),
            CommentVisibility.of(viewer, post, authorCircle, false),
            only,
            limit);
    var people =
        directory
            .require(
                rows.stream()
                    .flatMap(it -> Stream.of(it.writer(), it.rootWriter()))
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet()))
            .keySet();
    // Người viết gốc bị khoá thì cả nhánh không hiện.
    return rows.stream()
        .filter(it -> it.rootWriter() == null || people.contains(it.rootWriter()))
        .map(CommentWriter::writer)
        .filter(people::contains)
        .collect(Collectors.toCollection(LinkedHashSet::new));
  }
}
