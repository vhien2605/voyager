package vt.voyager.notification_service.adapter.inbound.restful.controller;

import jakarta.validation.Valid;
import java.time.Instant;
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
import vt.voyager.notification_service.adapter.inbound.facade.NotificationFacade;
import vt.voyager.notification_service.adapter.inbound.facade.RealtimeFacade;
import vt.voyager.notification_service.adapter.inbound.restful.dto.request.ReadAllRequest;
import vt.voyager.notification_service.adapter.inbound.restful.dto.response.BellResponse;
import vt.voyager.notification_service.adapter.inbound.restful.dto.response.TicketResponse;
import vt.voyager.notification_service.adapter.inbound.restful.dto.response.UnreadCountResponse;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {
  private final NotificationFacade facade;
  private final RealtimeFacade realtime;

  @GetMapping
  public BellResponse open(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(required = false) Long cursor,
      @RequestParam(defaultValue = "20") int size) {
    return facade.open(me(jwt), cursor, size);
  }

  @GetMapping("/unread-count")
  public UnreadCountResponse unreadCount(@AuthenticationPrincipal Jwt jwt) {
    return new UnreadCountResponse(facade.unreadCount(me(jwt)));
  }

  @PutMapping("/{id}/read")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void read(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
    facade.read(me(jwt), id);
  }

  @PutMapping("/read-all")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void readAll(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ReadAllRequest body) {
    facade.readUpTo(me(jwt), body.upTo());
  }

  @PostMapping("/ws-tickets")
  @ResponseStatus(HttpStatus.CREATED)
  public TicketResponse ticket(@AuthenticationPrincipal Jwt jwt) {
    return realtime.issueTicket(
        me(jwt),
        jwt.getClaimAsString("sid"),
        jwt.getIssuedAt() == null ? Instant.EPOCH : jwt.getIssuedAt());
  }

  private static UUID me(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }
}
