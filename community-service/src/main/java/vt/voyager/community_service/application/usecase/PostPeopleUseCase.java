package vt.voyager.community_service.application.usecase;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.port.inbound.PostPeoplePort;
import vt.voyager.community_service.domain.port.UserDirectoryPort;
import vt.voyager.community_service.domain.value.PeopleQuery;
import vt.voyager.community_service.domain.value.Person;
import vt.voyager.community_service.domain.value.UserId;

@RequiredArgsConstructor
public class PostPeopleUseCase implements PostPeoplePort {
  private static final int NEWEST_COMMENTS = 200;
  private static final int MAX_PEOPLE = 20;

  private final PostAccessUseCase access;
  private final CommentAccessUseCase commentAccess;
  private final CommentersUseCase commenters;
  private final UserDirectoryPort directory;

  @Override
  public List<Person> suggest(UUID me, boolean moderator, UUID postId, String q) {
    var query = PeopleQuery.of(q);
    var viewer = access.viewer(new UserId(me), moderator);
    var post = access.requireReadable(viewer, postId);
    var candidates = new LinkedHashSet<UserId>();
    candidates.add(post.authorId());
    candidates.addAll(
        commenters.recent(
            viewer, post, commentAccess.authorCircle(viewer, post), NEWEST_COMMENTS));
    candidates.remove(viewer.user());
    candidates.removeAll(viewer.circle().blocked());
    var people = directory.require(candidates);
    return candidates.stream()
        .map(people::get)
        .filter(it -> it != null && query.matches(it))
        .limit(MAX_PEOPLE)
        .toList();
  }
}
