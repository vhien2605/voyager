package vt.voyager.user_service.adapter.configuration;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.BlockingLoadBalancerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.converter.FormHttpMessageConverter;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.client.AuthorizedClientServiceOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProviderBuilder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.RemoveAuthorizedClientOAuth2AuthorizationFailureHandler;
import org.springframework.security.oauth2.client.endpoint.RestClientClientCredentialsTokenResponseClient;
import org.springframework.security.oauth2.client.http.OAuth2ErrorResponseErrorHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.client.OAuth2ClientHttpRequestInterceptor;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter;
import org.springframework.web.client.RestClient;
import vt.voyager.user_service.adapter.outbound.client.RecommendPeopleAdapter;
import vt.voyager.user_service.application.port.outbound.PeopleIndexPort;

/**
 * Lời gọi sang recommend-service, bằng client {@code user-service} chỉ có quyền tìm kiếm, không dùng
 * client quản trị tài khoản. {@link RestClient} không khai thành bean để không lẫn với client gọi
 * Keycloak.
 */
@Configuration
public class RecommendClientConfig {
  private static final String REGISTRATION = "keycloak-internal";
  private static final Duration TIMEOUT = Duration.ofSeconds(1);
  private static final Duration TOKEN_WAIT = Duration.ofMillis(200);

  @Bean
  PeopleIndexPort peopleIndexPort(
      BlockingLoadBalancerInterceptor balancer,
      ClientRegistrationRepository registrations,
      OAuth2AuthorizedClientService clients,
      @Value("${voyager.keycloak.internal-client-secret}") String secret) {
    var http =
        RestClient.builder()
            .requestFactory(requests())
            .requestInterceptor(serviceToken(registrations, clients))
            .requestInterceptor(balancer)
            .build();
    return new RecommendPeopleAdapter(http, !secret.isBlank());
  }

  private static OAuth2ClientHttpRequestInterceptor serviceToken(
      ClientRegistrationRepository registrations, OAuth2AuthorizedClientService clients) {
    var tokens = new RestClientClientCredentialsTokenResponseClient();
    tokens.setRestClient(
        RestClient.builder()
            .requestFactory(requests())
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
            .clientCredentials(
                it -> it.accessTokenResponseClient(tokens).clockSkew(Duration.ofSeconds(30)))
            .build());

    // Chỉ một người xin token một lúc; người khác chờ ngắn rồi đi đường dự phòng.
    var turn = new ReentrantLock();
    OAuth2AuthorizedClientManager oneAtATime =
        request -> {
          try {
            if (!turn.tryLock(TOKEN_WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
              throw busy();
            }
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw busy();
          }
          try {
            return manager.authorize(request);
          } finally {
            turn.unlock();
          }
        };

    var interceptor = new OAuth2ClientHttpRequestInterceptor(oneAtATime);
    interceptor.setClientRegistrationIdResolver(request -> REGISTRATION);
    // Một token chung: mặc định lấy người đang đăng nhập, mỗi người sẽ thành một token.
    var self =
        new AnonymousAuthenticationToken(
            REGISTRATION, "user-service", AuthorityUtils.createAuthorityList("SERVICE"));
    interceptor.setPrincipalResolver(request -> self);
    interceptor.setAuthorizationFailureHandler(
        new RemoveAuthorizedClientOAuth2AuthorizationFailureHandler(
            (client, principal, attributes) ->
                clients.removeAuthorizedClient(client, principal.getName()),
            Set.of(OAuth2ErrorCodes.INVALID_TOKEN, OAuth2ErrorCodes.INSUFFICIENT_SCOPE)));
    return interceptor;
  }

  private static OAuth2AuthorizationException busy() {
    return new OAuth2AuthorizationException(
        new OAuth2Error(OAuth2ErrorCodes.TEMPORARILY_UNAVAILABLE));
  }

  private static JdkClientHttpRequestFactory requests() {
    var factory =
        new JdkClientHttpRequestFactory(
            HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(TIMEOUT)
                .build());
    factory.setReadTimeout(TIMEOUT);
    return factory;
  }
}
