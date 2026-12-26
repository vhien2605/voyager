package vt.voyager.messaging_service.application.usecase;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.messaging_service.application.dto.FeedCursor;
import vt.voyager.messaging_service.application.dto.FeedMessage;
import vt.voyager.messaging_service.application.dto.FeedPage;
import vt.voyager.messaging_service.application.port.inbound.MessageFeedPort;
import vt.voyager.messaging_service.application.port.outbound.MessageFeedQueryPort;
import vt.voyager.messaging_service.domain.exception.InvalidFieldException;
import vt.voyager.messaging_service.domain.value.MessageId;

@RequiredArgsConstructor
public class MessageFeedUseCase implements MessageFeedPort {
  private static final int MAX_LOOKUP = 100;
  private static final int MAX_CHANGES = 500;

  private final MessageFeedQueryPort feed;

  @Override
  public List<FeedMessage> lookup(List<MessageId> ids) {
    if (ids == null || ids.isEmpty() || ids.size() > MAX_LOOKUP || ids.contains(null)) {
      throw new InvalidFieldException("ids");
    }
    return feed.find(ids);
  }

  @Override
  public FeedPage changes(Instant since, String afterId, int size) {
    if (size < 1 || size > MAX_CHANGES) {
      throw new InvalidFieldException("size");
    }
    // Lấy dư một dòng để biết còn trang sau.
    var found = feed.changedAfter(new FeedCursor(since, afterId), size + 1);
    var page = found.stream().limit(size).toList();
    return new FeedPage(page, found.size() > size ? page.getLast().cursor() : null);
  }

  @Override
  public List<UUID> removedSince(Instant since) {
    return feed.removedSince(since);
  }
}
