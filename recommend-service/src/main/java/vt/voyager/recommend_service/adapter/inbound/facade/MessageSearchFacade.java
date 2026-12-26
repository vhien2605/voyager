package vt.voyager.recommend_service.adapter.inbound.facade;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.recommend_service.adapter.inbound.restful.dto.request.SearchMessagesRequest;
import vt.voyager.recommend_service.adapter.inbound.restful.dto.response.SearchMessagesResponse;
import vt.voyager.recommend_service.application.dto.MessageHit;
import vt.voyager.recommend_service.application.port.inbound.MessageSearchPort;

@Component
@RequiredArgsConstructor
public class MessageSearchFacade {
  private final MessageSearchPort messages;

  public SearchMessagesResponse search(SearchMessagesRequest request) {
    var last = request.after();
    var after =
        last == null ? null : new MessageHit(last.conversationId(), last.seq(), last.sentAt());
    var found =
        messages.search(request.query(), request.conversationIds(), after, request.size());
    return new SearchMessagesResponse(
        found.stream()
            .map(
                it ->
                    new SearchMessagesResponse.Item(
                        it.conversationId(), it.seq(), it.sentAt().toString()))
            .toList());
  }
}
