package vt.voyager.user_service.adapter.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Service account chỉ có quyền xem sự kiện và quản lý user. Bỏ trống secret thì không đọc Keycloak. */
@ConfigurationProperties("voyager.keycloak")
public record KeycloakProperties(
    String baseUrl, String realm, String clientId, String clientSecret) {}
