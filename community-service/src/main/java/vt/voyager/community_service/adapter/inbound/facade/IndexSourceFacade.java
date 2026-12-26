package vt.voyager.community_service.adapter.inbound.facade;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.HashtagActivityRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.HashtagActivityResponse;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostCopiesResponse;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostCopyPageResponse;
import vt.voyager.community_service.application.dto.PostSource;
import vt.voyager.community_service.application.port.inbound.IndexSourcePort;

@Component
@RequiredArgsConstructor
public class IndexSourceFacade {
  private final IndexSourcePort sources;

  public PostCopiesResponse posts(List<UUID> ids) {
    return new PostCopiesResponse(sources.posts(ids).stream().map(IndexSourceFacade::copy).toList());
  }

  public PostCopyPageResponse postsAfter(UUID after, int limit) {
    var page = sources.postsAfter(after, limit);
    return new PostCopyPageResponse(
        page.items().stream().map(IndexSourceFacade::copy).toList(), page.next());
  }

  public HashtagActivityResponse hashtags(HashtagActivityRequest request) {
    var page = sources.hashtags(request.after(), request.size());
    return new HashtagActivityResponse(
        page.items().stream()
            .map(it -> new HashtagActivityResponse.Item(it.tag(), it.people(), it.score()))
            .toList(),
        page.next());
  }

  private static PostCopiesResponse.Copy copy(PostSource it) {
    return new PostCopiesResponse.Copy(
        it.id(),
        it.version(),
        it.authorId(),
        it.createdAt(),
        it.visibility().name(),
        it.published(),
        it.broken(),
        it.shared(),
        it.people(),
        content(it.live()),
        it.draft() == null ? null : content(it.draft()));
  }

  private static PostCopiesResponse.Content content(PostSource.Content it) {
    return new PostCopiesResponse.Content(it.text(), List.copyOf(it.hashtags()));
  }
}
