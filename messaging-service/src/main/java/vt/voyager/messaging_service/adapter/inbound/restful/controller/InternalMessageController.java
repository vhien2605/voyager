package vt.voyager.messaging_service.adapter.inbound.restful.controller;

import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.messaging_service.adapter.inbound.facade.InternalMessageFacade;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.request.LookupRequest;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.response.MessageChangesResponse;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.response.MessageLookupResponse;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.response.RemovedConversationsResponse;

/** API nội bộ cho recommend-service; quyền kiểm ở {@code SecurityConfig}. */
@RestController
@RequestMapping("/internal")
@RequiredArgsConstructor
public class InternalMessageController {
  private final InternalMessageFacade facade;

  @PostMapping("/messages/lookup")
  public MessageLookupResponse lookup(@RequestBody LookupRequest body) {
    return facade.lookup(body);
  }

  @GetMapping("/messages/changes")
  public MessageChangesResponse changes(
      @RequestParam Instant since,
      @RequestParam(required = false) String afterId,
      @RequestParam int size) {
    return facade.changes(since, afterId, size);
  }

  @GetMapping("/conversations/removed")
  public RemovedConversationsResponse removed(@RequestParam Instant since) {
    return facade.removed(since);
  }
}
