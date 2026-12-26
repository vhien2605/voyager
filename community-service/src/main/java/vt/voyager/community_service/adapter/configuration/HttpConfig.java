package vt.voyager.community_service.adapter.configuration;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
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

/** Chờ có hạn: user-service hay Keycloak chậm thì trả lời trong vài giây, không treo. */
@Configuration
public class HttpConfig {
  private static final String REGISTRATION = "keycloak";
  private static final Duration READ_TIMEOUT = Duration.ofSeconds(2);
  private static final Duration SEARCH_TIMEOUT = Duration.ofMillis(1500);
  private static final Duration FEED_TIMEOUT = Duration.ofSeconds(1);
  private static final Duration TOKEN_WAIT = Duration.ofMillis(500);

  /** Tên máy trong URL là tên service trên Eureka; mỗi lời gọi mang token của chính service. */
  @Bean
  RestClient userService(
      BlockingLoadBalancerInterceptor balancer,
      ClientRegistrationRepository registrations,
      OAuth2AuthorizedClientService clients) {
    return RestClient.builder()
        .requestFactory(requests(READ_TIMEOUT))
        .requestInterceptor(serviceToken(registrations, clients))
        .requestInterceptor(balancer)
        .build();
  }

  /** Riêng cho recommend-service: quá 1,5 giây thì báo tìm kiếm tạm chưa dùng được. */
  @Bean
  RestClient recommendService(
      BlockingLoadBalancerInterceptor balancer,
      ClientRegistrationRepository registrations,
      OAuth2AuthorizedClientService clients) {
    return RestClient.builder()
        .requestFactory(requests(SEARCH_TIMEOUT))
        .requestInterceptor(serviceToken(registrations, clients))
        .requestInterceptor(balancer)
        .build();
  }

  /** Sở thích và đề xuất cho bảng tin: quá 1 giây thì bảng tin làm không có chúng (N25). */
  @Bean
  RestClient feedServices(
      BlockingLoadBalancerInterceptor balancer,
      ClientRegistrationRepository registrations,
      OAuth2AuthorizedClientService clients) {
    return RestClient.builder()
        .requestFactory(requests(FEED_TIMEOUT))
        .requestInterceptor(serviceToken(registrations, clients))
        .requestInterceptor(balancer)
        .build();
  }

  /** Người gọi là listener, job hay virtual thread, không gắn với request nào. */
  private static OAuth2ClientHttpRequestInterceptor serviceToken(
      ClientRegistrationRepository registrations, OAuth2AuthorizedClientService clients) {
    var tokens = new RestClientClientCredentialsTokenResponseClient();
    tokens.setRestClient(
        RestClient.builder()
            .requestFactory(requests(READ_TIMEOUT))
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

    // Spring không gộp các lần xin đồng thời: 100 người gọi lúc chưa có token là 100 lần xin.
    // Chờ lượt ngắn: Keycloak treo thì người đến sau bỏ cuộc để kịp trả 503 trong 3 giây.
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
            REGISTRATION, "community-service", AuthorityUtils.createAuthorityList("SERVICE"));
    interceptor.setPrincipalResolver(request -> self);
    // Token bị trả 401 thì bỏ, lần gọi sau xin token mới. 403 cũng vậy (mặc định Spring giữ lại):
    // token lấy trước khi Keycloak cấp thêm quyền sẽ thiếu quyền tới khi hết hạn.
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

  private static JdkClientHttpRequestFactory requests(Duration readTimeout) {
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
