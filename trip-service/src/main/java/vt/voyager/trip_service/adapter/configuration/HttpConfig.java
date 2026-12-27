package vt.voyager.trip_service.adapter.configuration;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.cloud.client.loadbalancer.BlockingLoadBalancerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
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

/** Client HTTP có timeout; tên máy trong URL là tên service trên Eureka. */
@Configuration
public class HttpConfig {
  private static final Duration PLACE_TIMEOUT = Duration.ofSeconds(2);
  /** ADR-034: quan hệ xã hội cần cho lệnh mời; tên chỉ để hiển thị nên chờ ngắn hơn. */
  private static final Duration SOCIAL_TIMEOUT = Duration.ofSeconds(2);
  private static final Duration NAMES_TIMEOUT = Duration.ofSeconds(1);
  private static final Duration TOKEN_WAIT = Duration.ofMillis(500);
  private static final String REGISTRATION = "keycloak";
  /** ADR-031: OSRM chậm hơn mức này thì dùng ước tính. */
  private static final Duration OSRM_TIMEOUT = Duration.ofMillis(1500);

  /** API công khai của place-service: không cần token. */
  @Bean
  RestClient placeService(BlockingLoadBalancerInterceptor balancer) {
    return RestClient.builder()
        .requestFactory(requests(PLACE_TIMEOUT))
        .requestInterceptor(balancer)
        .build();
  }

  /** API nội bộ của user-service: quan hệ xã hội (2 giây), mang token của trip-service. */
  @Bean
  RestClient userService(
      BlockingLoadBalancerInterceptor balancer, OAuth2ClientHttpRequestInterceptor serviceToken) {
    return RestClient.builder()
        .requestFactory(requests(SOCIAL_TIMEOUT))
        .requestInterceptor(serviceToken)
        .requestInterceptor(balancer)
        .build();
  }

  /** Tên và ảnh thành viên (1 giây): chậm thì hiện không tên. */
  @Bean
  RestClient userNames(
      BlockingLoadBalancerInterceptor balancer, OAuth2ClientHttpRequestInterceptor serviceToken) {
    return RestClient.builder()
        .requestFactory(requests(NAMES_TIMEOUT))
        .requestInterceptor(serviceToken)
        .requestInterceptor(balancer)
        .build();
  }

  /**
   * Một token client credentials chung cho mọi lời gọi tới user-service, xin lại khi hết hạn hoặc bị
   * từ chối. Lần xin đầu được xếp lượt để nhiều request cùng lúc không xin nhiều token.
   */
  @Bean
  OAuth2ClientHttpRequestInterceptor serviceToken(
      ClientRegistrationRepository registrations, OAuth2AuthorizedClientService clients) {
    var tokens = new RestClientClientCredentialsTokenResponseClient();
    tokens.setRestClient(
        RestClient.builder()
            .requestFactory(requests(SOCIAL_TIMEOUT))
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
    // Token của chính service, không theo người đang đăng nhập.
    var self =
        new AnonymousAuthenticationToken(
            REGISTRATION, "trip-service", AuthorityUtils.createAuthorityList("SERVICE"));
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

  /**
   * OSRM tự host: địa chỉ thật trong cấu hình, không qua Eureka. Client JDK mặc định gửi hai dòng
   * {@code Accept-Encoding} (gzip rồi deflate); osrm-routed chỉ đọc dòng cuối, ghi {@code
   * Content-Encoding: deflate} nhưng vẫn nén gzip, nên giải nén hỏng. Chỉ xin gzip.
   */
  @Bean
  RestClient osrm() {
    return RestClient.builder()
        .requestFactory(requests(OSRM_TIMEOUT))
        .defaultHeader(HttpHeaders.ACCEPT_ENCODING, "gzip")
        .build();
  }

  static JdkClientHttpRequestFactory requests(Duration readTimeout) {
    var factory =
        new JdkClientHttpRequestFactory(
            HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(1))
                .build());
    factory.setReadTimeout(readTimeout);
    return factory;
  }
}
