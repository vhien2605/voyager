package vt.voyager.recommend_service.adapter.configuration;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Set;
import org.springframework.cloud.client.loadbalancer.BlockingLoadBalancerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.converter.FormHttpMessageConverter;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.client.AuthorizedClientServiceOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProviderBuilder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.RemoveAuthorizedClientOAuth2AuthorizationFailureHandler;
import org.springframework.security.oauth2.client.endpoint.RestClientClientCredentialsTokenResponseClient;
import org.springframework.security.oauth2.client.http.OAuth2ErrorResponseErrorHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.client.OAuth2ClientHttpRequestInterceptor;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter;
import org.springframework.web.client.RestClient;

/** Chờ có hạn: service nguồn hay Keycloak treo thì bỏ sau vài giây rồi thử lại sau. */
@Configuration
public class HttpConfig {
  private static final String REGISTRATION = "keycloak";
  private static final Duration READ_TIMEOUT = Duration.ofSeconds(2);
  /**
   * Đếm số người của một trang hashtag mất vài giây khi nhiều bài; chỉ lượt theo lịch gọi, không
   * có người dùng hay giao dịch nào chờ.
   */
  private static final Duration ACTIVITY_TIMEOUT = Duration.ofSeconds(10);

  /** Tên máy trong URL là tên service trên Eureka; mỗi lời gọi mang token của chính service. */
  @Bean
  RestClient messagingService(
      BlockingLoadBalancerInterceptor balancer,
      ClientRegistrationRepository registrations,
      OAuth2AuthorizedClientService clients) {
    return client(balancer, registrations, clients, READ_TIMEOUT);
  }

  @Bean
  RestClient communityService(
      BlockingLoadBalancerInterceptor balancer,
      ClientRegistrationRepository registrations,
      OAuth2AuthorizedClientService clients) {
    return client(balancer, registrations, clients, READ_TIMEOUT);
  }

  @Bean
  RestClient userService(
      BlockingLoadBalancerInterceptor balancer,
      ClientRegistrationRepository registrations,
      OAuth2AuthorizedClientService clients) {
    return client(balancer, registrations, clients, READ_TIMEOUT);
  }

  @Bean
  RestClient communityActivity(
      BlockingLoadBalancerInterceptor balancer,
      ClientRegistrationRepository registrations,
      OAuth2AuthorizedClientService clients) {
    return client(balancer, registrations, clients, ACTIVITY_TIMEOUT);
  }

  private static RestClient client(
      BlockingLoadBalancerInterceptor balancer,
      ClientRegistrationRepository registrations,
      OAuth2AuthorizedClientService clients,
      Duration readTimeout) {
    return RestClient.builder()
        .requestFactory(requests(readTimeout))
        .requestInterceptor(serviceToken(registrations, clients))
        .requestInterceptor(balancer)
        .build();
  }

  /** Người gọi là listener và job, không gắn với request nào; các lời gọi nối tiếp nhau. */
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

    var interceptor = new OAuth2ClientHttpRequestInterceptor(manager);
    interceptor.setClientRegistrationIdResolver(request -> REGISTRATION);
    // Một token chung: mặc định lấy người đang đăng nhập, mỗi người sẽ thành một token.
    var self =
        new AnonymousAuthenticationToken(
            REGISTRATION, "recommend-service", AuthorityUtils.createAuthorityList("SERVICE"));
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
