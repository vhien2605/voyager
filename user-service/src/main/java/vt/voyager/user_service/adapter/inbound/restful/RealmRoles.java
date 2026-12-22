package vt.voyager.user_service.adapter.inbound.restful;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.security.oauth2.jwt.Jwt;

/** Role của realm trong access token. */
public final class RealmRoles {
  private RealmRoles() {}

  public static Set<String> of(Jwt jwt) {
    Map<String, Object> access = jwt.getClaimAsMap("realm_access");
    if (access == null || !(access.get("roles") instanceof java.util.Collection<?> roles)) {
      return Set.of();
    }
    return roles.stream().map(String::valueOf).collect(Collectors.toSet());
  }
}
