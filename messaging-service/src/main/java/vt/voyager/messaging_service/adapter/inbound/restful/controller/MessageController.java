package vt.voyager.messaging_service.adapter.inbound.restful.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.messaging_service.adapter.inbound.facade.MessageFacade;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.request.SendMessageRequest;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.response.MessagePageResponse;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.response.MessageResponse;

@RestController
@RequestMapping("/api/conversations/{id}/messages")
@RequiredArgsConstructor
public class MessageController {
  private final MessageFacade facade;

  @GetMapping
  public MessagePageResponse page(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @RequestParam(required = false) Long before,
      @RequestParam(required = false) Long after,
      @RequestParam(required = false) Long around,
      @RequestParam(required = false) Integer size) {
    return facade.page(me(jwt), id, before, after, around, size);
  }

  @GetMapping("/{seq}")
  public MessageResponse get(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable long seq) {
    return facade.get(me(jwt), id, seq);
  }

  @PostMapping
  public ResponseEntity<MessageResponse> send(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @Valid @RequestBody SendMessageRequest body) {
    var sent =
        facade.send(
            me(jwt),
            id,
            body.clientMessageId(),
            body.text(),
            body.replyToSeq(),
            body.attachmentIds(),
            body.sharedPostId());
    return ResponseEntity.status(sent.created() ? HttpStatus.CREATED : HttpStatus.OK)
        .body(sent.message());
  }

  @DeleteMapping("/{seq}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void recall(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable long seq) {
    facade.recall(me(jwt), id, seq);
  }

  private static UUID me(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }
}
