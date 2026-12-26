package vt.voyager.recommend_service.adapter.inbound.restful.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.recommend_service.adapter.inbound.facade.MessageSearchFacade;
import vt.voyager.recommend_service.adapter.inbound.restful.dto.request.SearchMessagesRequest;
import vt.voyager.recommend_service.adapter.inbound.restful.dto.response.SearchMessagesResponse;

@RestController
@RequiredArgsConstructor
public class InternalSearchController {
  private final MessageSearchFacade messages;

  @PostMapping("/internal/search/messages")
  SearchMessagesResponse search(@Valid @RequestBody SearchMessagesRequest request) {
    return messages.search(request);
  }
}
