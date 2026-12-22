package vt.voyager.user_service.adapter.inbound.restful.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.user_service.adapter.inbound.facade.AdminFacade;
import vt.voyager.user_service.adapter.inbound.restful.RealmRoles;
import vt.voyager.user_service.adapter.inbound.restful.dto.request.AccountStatusRequest;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.AccountPageResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.AccountResponse;

/** Cấp bậc được kiểm trong use case để mọi lần bị từ chối đều có audit. */
@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
public class AdminController {
  private final AdminFacade facade;

  @GetMapping
  public AccountPageResponse search(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return facade.search(actor(jwt), RealmRoles.of(jwt), q, page, size);
  }

  @PutMapping("/{userId}/status")
  public AccountResponse status(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID userId,
      @RequestBody AccountStatusRequest request) {
    return facade.changeStatus(actor(jwt), RealmRoles.of(jwt), userId, request.locked());
  }

  @PutMapping("/{userId}/roles/{role}")
  public AccountResponse grant(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId, @PathVariable String role) {
    return facade.changeRole(actor(jwt), RealmRoles.of(jwt), userId, role, true);
  }

  @DeleteMapping("/{userId}/roles/{role}")
  public AccountResponse revoke(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId, @PathVariable String role) {
    return facade.changeRole(actor(jwt), RealmRoles.of(jwt), userId, role, false);
  }

  private static UUID actor(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }
}
