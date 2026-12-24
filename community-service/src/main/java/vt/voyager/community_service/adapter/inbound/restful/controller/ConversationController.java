package vt.voyager.community_service.adapter.inbound.restful.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.community_service.adapter.inbound.facade.ConversationFacade;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.OpenDirectRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.ConversationResponse;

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

  @GetMapping("/{id}")
  public ConversationResponse view(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    return facade.view(UUID.fromString(jwt.getSubject()), id);
  }
}
