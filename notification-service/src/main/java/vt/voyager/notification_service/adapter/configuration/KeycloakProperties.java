package vt.voyager.notification_service.adapter.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("voyager.keycloak")
public record KeycloakProperties(
    String baseUrl, String realm, String clientId, String clientSecret) {}
