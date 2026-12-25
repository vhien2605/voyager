package vt.voyager.community_service.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.HashtagPostsRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostPageResponse;
import vt.voyager.community_service.application.port.inbound.HashtagPort;

/** Không mở giao dịch: chỉ đọc, và có hỏi user-service. */
@Component
@RequiredArgsConstructor
public class HashtagFacade {
  private final HashtagPort hashtags;
  private final PostResponses responses;
  private final PostCursors cursors;

  public PostPageResponse posts(UUID me, HashtagPostsRequest request) {
    var page =
        hashtags.posts(
            me,
            request.tag(),
            request.cursor() == null ? null : cursors.position(request.cursor()),
            request.size());
    return new PostPageResponse(
        responses.of(page.items()), page.next() == null ? null : cursors.of(page.next()));
  }
}
