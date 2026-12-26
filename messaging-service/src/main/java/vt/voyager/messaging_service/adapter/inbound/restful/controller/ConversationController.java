package vt.voyager.messaging_service.adapter.inbound.restful.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.messaging_service.adapter.inbound.facade.ConversationFacade;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.request.MarkReadRequest;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.request.MuteRequest;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.request.OpenDirectRequest;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.response.ConversationPageResponse;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.response.ConversationResponse;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.response.UnreadCountResponse;

@RestController
@RequestMapping("/api/conversations")
@RequiredArgsConstructor
public class ConversationController {
  private final ConversationFacade facade;

  @PostMapping("/direct")
  public ConversationResponse openDirect(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody OpenDirectRequest body) {
    return facade.openDirect(UUID.fromString(jwt.getSubject()), body.userId());
  }

  @GetMapping
  public ConversationPageResponse list(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(required = false) String cursor,
      @RequestParam(required = false) Integer size) {
    return facade.list(UUID.fromString(jwt.getSubject()), cursor, size);
  }

  @GetMapping("/unread-count")
  public UnreadCountResponse unreadCount(@AuthenticationPrincipal Jwt jwt) {
    return new UnreadCountResponse(facade.unreadCount(UUID.fromString(jwt.getSubject())));
  }

  @PutMapping("/{id}/read")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void markRead(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @Valid @RequestBody MarkReadRequest body) {
    facade.markRead(UUID.fromString(jwt.getSubject()), id, body.seq());
  }

  @PutMapping("/{id}/mute")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void mute(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @Valid @RequestBody MuteRequest body) {
    facade.mute(UUID.fromString(jwt.getSubject()), id, body.muted());
  }

  @GetMapping("/{id}")
  public ConversationResponse view(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    return facade.view(UUID.fromString(jwt.getSubject()), id);
  }
}
