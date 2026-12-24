package vt.voyager.user_service.adapter.inbound.restful.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.user_service.adapter.inbound.facade.AvatarFacade;
import vt.voyager.user_service.adapter.inbound.restful.dto.request.AvatarTicketRequest;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.AvatarResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.AvatarTicketResponse;

@RestController
@RequestMapping("/api/users/me/avatar/tickets")
@RequiredArgsConstructor
public class AvatarController {
  private final AvatarFacade facade;

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public AvatarTicketResponse create(
      @AuthenticationPrincipal Jwt jwt, @RequestBody AvatarTicketRequest request) {
    return facade.createTicket(
        UUID.fromString(jwt.getSubject()), request.contentType(), request.contentLength());
  }

  @PostMapping("/{ticketId}/confirm")
  @ResponseStatus(HttpStatus.ACCEPTED)
  public AvatarResponse confirm(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID ticketId) {
    return facade.confirmUpload(UUID.fromString(jwt.getSubject()), ticketId);
  }
}
