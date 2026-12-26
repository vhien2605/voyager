package vt.voyager.messaging_service.adapter.inbound.restful.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.messaging_service.adapter.inbound.facade.GroupFacade;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.request.AddMembersRequest;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.request.CreateGroupRequest;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.request.RenameGroupRequest;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.response.ConversationResponse;

@RestController
@RequestMapping("/api/conversations")
@RequiredArgsConstructor
public class GroupController {
  private final GroupFacade facade;

  @PostMapping("/groups")
  public ResponseEntity<ConversationResponse> create(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateGroupRequest body) {
    var result = facade.create(me(jwt), body.clientRequestId(), body.name(), body.memberIds());
    return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
        .body(result.group());
  }

  @PatchMapping("/{id}")
  public ConversationResponse rename(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @Valid @RequestBody RenameGroupRequest body) {
    return facade.rename(me(jwt), id, body.name(), body.version());
  }

  @PostMapping("/{id}/members")
  public ConversationResponse add(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @RequestBody AddMembersRequest body) {
    return facade.add(me(jwt), id, body.userIds());
  }

  @DeleteMapping("/{id}/members/{userId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void remove(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID userId) {
    facade.remove(me(jwt), id, userId);
  }

  private static UUID me(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }
}
