package vt.voyager.messaging_service.application.port.inbound;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import vt.voyager.messaging_service.application.dto.FeedMessage;
import vt.voyager.messaging_service.application.dto.FeedPage;
import vt.voyager.messaging_service.domain.value.MessageId;

/** Tin gốc cho Search index; không xét người xem. */
public interface MessageFeedPort {
  /** 1 tới 100 tin; tin không còn thì không có trong kết quả. */
  List<FeedMessage> lookup(List<MessageId> ids);

  /** Tin đổi từ mốc này, cũ trước, 1 tới 500 tin; {@code afterId} null là từ đầu mốc. */
  FeedPage changes(Instant since, String afterId, int size);

  List<UUID> removedSince(Instant since);
}
