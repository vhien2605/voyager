package vt.voyager.user_service.adapter.configuration;

import java.net.http.HttpClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.converter.FormHttpMessageConverter;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.client.AuthorizedClientServiceOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProviderBuilder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.endpoint.RestClientClientCredentialsTokenResponseClient;
import org.springframework.security.oauth2.client.http.OAuth2ErrorResponseErrorHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.client.OAuth2ClientHttpRequestInterceptor;
import org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter;
import org.springframework.web.client.RestClient;

/** RestClient gọi Keycloak: token client credentials do Spring Security giữ và làm mới. */
@Configuration
public class KeycloakClientConfig {

  private static final String REGISTRATION = "keycloak";

  /** Tên cố định: mặc định sẽ lấy người đang gọi API và giữ mỗi người một token. */
  private static final Authentication SERVICE =
      new AnonymousAuthenticationToken(
          "user-service", "user-service", AuthorityUtils.createAuthorityList("ROLE_SERVICE"));

  /** Bản dùng được ngoài request, vì job định kỳ cũng gọi. */
  @Bean
  OAuth2AuthorizedClientManager keycloakClientManager(
      ClientRegistrationRepository registrations,
      OAuth2AuthorizedClientService clients,
      KeycloakProperties keycloak) {
    var tokens = new RestClientClientCredentialsTokenResponseClient();
    tokens.setRestClient(
        RestClient.builder()
            .requestFactory(requestFactory(keycloak))
            .configureMessageConverters(
                converters ->
                    converters
                        .addCustomConverter(new FormHttpMessageConverter())
                        .addCustomConverter(new OAuth2AccessTokenResponseHttpMessageConverter()))
            .defaultStatusHandler(new OAuth2ErrorResponseErrorHandler())
            .build());
    var manager = new AuthorizedClientServiceOAuth2AuthorizedClientManager(registrations, clients);
    manager.setAuthorizedClientProvider(
        OAuth2AuthorizedClientProviderBuilder.builder()
            .clientCredentials(it -> it.accessTokenResponseClient(tokens))
            .build());
    return manager;
  }

  @Bean
  RestClient keycloakRestClient(
      OAuth2AuthorizedClientManager manager,
      OAuth2AuthorizedClientService clients,
      KeycloakProperties keycloak) {
    var oauth2 = new OAuth2ClientHttpRequestInterceptor(manager);
    oauth2.setClientRegistrationIdResolver(request -> REGISTRATION);
    oauth2.setPrincipalResolver(request -> SERVICE);
    // Token bị trả 401 thì bỏ, lần gọi sau xin token mới.
    oauth2.setAuthorizationFailureHandler(
        OAuth2ClientHttpRequestInterceptor.authorizationFailureHandler(clients));
    return RestClient.builder()
        .requestFactory(requestFactory(keycloak))
        .requestInterceptor(oauth2)
        .build();
  }

  /** Client của JDK: không có hàng chờ kết nối nằm ngoài hai giới hạn thời gian. */
  private static ClientHttpRequestFactory requestFactory(KeycloakProperties keycloak) {
    var factory =
        new JdkClientHttpRequestFactory(
            HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(keycloak.connectTimeout())
                .build());
    factory.setReadTimeout(keycloak.readTimeout());
    return factory;
  }
}
