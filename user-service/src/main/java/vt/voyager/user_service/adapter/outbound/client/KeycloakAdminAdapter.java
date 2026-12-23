package vt.voyager.user_service.adapter.outbound.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vt.voyager.user_service.adapter.configuration.KeycloakProperties;
import vt.voyager.user_service.domain.exception.IdentityProviderUnavailableException;
import vt.voyager.user_service.domain.port.AccountAdminPort;
import vt.voyager.user_service.domain.value.RoleLevel;
import vt.voyager.user_service.domain.value.UserId;

@Component
@RequiredArgsConstructor
public class KeycloakAdminAdapter implements AccountAdminPort {

  private record Role(String id, String name) {}

  private final KeycloakProperties keycloak;
  private final KeycloakTokens tokens;
  private final RestClient http = RestClient.create();

  @Override
  public Optional<RoleLevel> roleLevel(UserId userId) {
    return calling(
        () -> {
          try {
            // Composite: role cấp cao đã gồm các role thấp hơn.
            List<String> names =
                roles(userId, "/composite").stream().map(Role::name).toList();
            return Optional.of(RoleLevel.highestOf(names));
          } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
          }
        });
  }

  @Override
  public void setLocked(UserId userId, boolean locked) {
    calling(
        () -> {
          String token = tokens.accessToken();
          // Gửi lại cả bản ghi: Keycloak coi trường thiếu là xoá.
          Map<String, Object> user =
              new HashMap<>(
                  http.get()
                      .uri(userUrl(""), keycloak.realm(), userId.value())
                      .header("Authorization", "Bearer " + token)
                      .retrieve()
                      .body(new ParameterizedTypeReference<Map<String, Object>>() {}));
          user.put("enabled", !locked);
          http.put()
              .uri(userUrl(""), keycloak.realm(), userId.value())
              .header("Authorization", "Bearer " + token)
              .contentType(MediaType.APPLICATION_JSON)
              .body(user)
              .retrieve()
              .toBodilessEntity();
          if (locked) {
            http.post()
                .uri(userUrl("/logout"), keycloak.realm(), userId.value())
                .header("Authorization", "Bearer " + token)
                .retrieve()
                .toBodilessEntity();
          }
          return null;
        });
  }

  @Override
  public void grantRole(UserId userId, RoleLevel role) {
    mapRole(HttpMethod.POST, userId, role, "/available");
  }

  @Override
  public void revokeRole(UserId userId, RoleLevel role) {
    mapRole(HttpMethod.DELETE, userId, role, "");
  }

  /**
   * Lấy id role từ danh sách của chính người đó, nên service account không cần quyền xem realm. Không
   * có trong danh sách nghĩa là đã ở trạng thái mong muốn.
   */
  private void mapRole(HttpMethod method, UserId userId, RoleLevel role, String from) {
    calling(
        () -> {
          roles(userId, from).stream()
              .filter(it -> it.name().equals(role.name()))
              .findFirst()
              .ifPresent(
                  found ->
                      http.method(method)
                          .uri(
                              userUrl("/role-mappings/realm"), keycloak.realm(), userId.value())
                          .header("Authorization", "Bearer " + tokens.accessToken())
                          .contentType(MediaType.APPLICATION_JSON)
                          .body(List.of(found))
                          .retrieve()
                          .toBodilessEntity());
          return null;
        });
  }

  private List<Role> roles(UserId userId, String kind) {
    return http.get()
        .uri(userUrl("/role-mappings/realm" + kind), keycloak.realm(), userId.value())
        .header("Authorization", "Bearer " + tokens.accessToken())
        .retrieve()
        .body(new ParameterizedTypeReference<List<Role>>() {});
  }

  private String userUrl(String suffix) {
    return keycloak.baseUrl() + "/admin/realms/{realm}/users/{userId}" + suffix;
  }

  private static <T> T calling(Supplier<T> call) {
    try {
      return call.get();
    } catch (RestClientException e) {
      throw new IdentityProviderUnavailableException(e);
    }
  }
}
