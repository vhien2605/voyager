package vt.voyager.community_service.adapter.inbound.facade;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.HashtagSearchRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.PostSearchRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.HashtagsResponse;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostPageResponse;
import vt.voyager.community_service.application.dto.HashtagCount;
import vt.voyager.community_service.application.port.inbound.HashtagSearchPort;
import vt.voyager.community_service.application.port.inbound.PostSearchPort;

/** Không mở giao dịch: chỉ đọc, và có gọi service khác. */
@Component
@RequiredArgsConstructor
public class SearchFacade {
  private final PostSearchPort posts;
  private final HashtagSearchPort hashtags;
  private final PostResponses responses;
  private final PostCursors cursors;

  public PostPageResponse posts(UUID me, PostSearchRequest request) {
    var page =
        posts.posts(
            me,
            request.q(),
            request.cursor() == null ? null : cursors.position(request.cursor()),
            request.size());
    return new PostPageResponse(
        responses.of(page.items()), page.next() == null ? null : cursors.of(page.next()));
  }

  public HashtagsResponse suggest(UUID me, HashtagSearchRequest request) {
    return response(hashtags.suggest(me, request.q(), request.limit()));
  }

  public HashtagsResponse trending() {
    return response(hashtags.trending());
  }

  private static HashtagsResponse response(List<HashtagCount> found) {
    return new HashtagsResponse(
        found.stream().map(it -> new HashtagsResponse.Item(it.tag(), it.people())).toList());
  }
}
