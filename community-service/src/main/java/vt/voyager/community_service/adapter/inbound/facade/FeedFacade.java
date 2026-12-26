package vt.voyager.community_service.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.FeedResponse;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostPageResponse;
import vt.voyager.community_service.application.port.inbound.FeedPort;

/** Không mở giao dịch: chỉ đọc, và có hỏi user-service. */
@Component
@RequiredArgsConstructor
public class FeedFacade {
  private final FeedPort feed;
  private final PostResponses responses;
  private final PostCursors cursors;

  public FeedResponse feed(UUID me, String cursor, Integer size) {
    var page = feed.feed(me, cursor == null ? null : cursors.feed(cursor), size);
    return new FeedResponse(
        page.items().stream()
            .map(it -> new FeedResponse.Item(responses.of(it.post()), it.followable()))
            .toList(),
        page.next() == null ? null : cursors.of(page.next()),
        page.emptyCircle());
  }

  public PostPageResponse ofAuthor(UUID me, UUID authorId, String cursor, Integer size) {
    var page = feed.ofAuthor(me, authorId, cursor == null ? null : cursors.position(cursor), size);
    return new PostPageResponse(
        responses.of(page.items()), page.next() == null ? null : cursors.of(page.next()));
  }
}
