package vt.voyager.messaging_service.adapter.inbound.facade;

import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.request.LookupRequest;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.response.FeedMessageResponse;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.response.MessageChangesResponse;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.response.MessageLookupResponse;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.response.RemovedConversationsResponse;
import vt.voyager.messaging_service.application.dto.FeedMessage;
import vt.voyager.messaging_service.application.port.inbound.MessageFeedPort;
import vt.voyager.messaging_service.domain.value.ConversationId;
import vt.voyager.messaging_service.domain.value.MessageId;

/** Chỉ đọc, cho recommend-service. */
@Component
@RequiredArgsConstructor
public class InternalMessageFacade {
  private final MessageFeedPort feed;

  public MessageLookupResponse lookup(LookupRequest request) {
    var ids =
        request.ids() == null
            ? null
            : request.ids().stream().map(InternalMessageFacade::id).toList();
    return new MessageLookupResponse(
        feed.lookup(ids).stream().map(InternalMessageFacade::message).toList());
  }

  public MessageChangesResponse changes(Instant since, String afterId, int size) {
    var page = feed.changes(since, afterId, size);
    var next = page.next();
    return new MessageChangesResponse(
        page.items().stream().map(InternalMessageFacade::message).toList(),
        next == null ? null : new MessageChangesResponse.Next(next.changedAt(), next.id()));
  }

  public RemovedConversationsResponse removed(Instant since) {
    return new RemovedConversationsResponse(feed.removedSince(since));
  }

  /** Thiếu trường thì trả null cho use case từ chối. */
  private static MessageId id(LookupRequest.Ref ref) {
    return ref == null || ref.conversationId() == null || ref.seq() == null
        ? null
        : new MessageId(new ConversationId(ref.conversationId()), ref.seq());
  }

  private static FeedMessageResponse message(FeedMessage it) {
    return new FeedMessageResponse(it.conversationId(), it.seq(), it.sentAt(), it.text());
  }
}
