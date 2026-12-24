package vt.voyager.notification_service.adapter.configuration;

import java.net.http.HttpClient;
import java.time.Duration;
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
import org.springframework.security.oauth2.client.endpoint.RestClientClientCredentialsTokenResponseClient;
import org.springframework.security.oauth2.client.http.OAuth2ErrorResponseErrorHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.client.OAuth2ClientHttpRequestInterceptor;
import org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter;
import org.springframework.web.client.RestClient;

/** Chờ có hạn: user-service hay Keycloak chậm thì chuông vẫn phải mở được. */
@Configuration
public class HttpConfig {
  private static final String REGISTRATION = "keycloak";

  /** Tên máy trong URL là tên service trên Eureka; mỗi lời gọi mang token của chính service. */
  @Bean
  RestClient userService(
      BlockingLoadBalancerInterceptor balancer,
      ClientRegistrationRepository registrations,
      OAuth2AuthorizedClientService clients) {
    return RestClient.builder()
        .requestFactory(requests())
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

    // Spring không gộp các lần xin đồng thời: 100 người gọi lúc chưa có token là 100 lần xin.
    OAuth2AuthorizedClientManager oneAtATime =
        request -> {
          synchronized (manager) {
            return manager.authorize(request);
          }
        };

    var interceptor = new OAuth2ClientHttpRequestInterceptor(oneAtATime);
    interceptor.setClientRegistrationIdResolver(request -> REGISTRATION);
    // Một token chung: mặc định lấy người đang đăng nhập, mỗi người sẽ thành một token.
    var self =
        new AnonymousAuthenticationToken(
            REGISTRATION, "notification-service", AuthorityUtils.createAuthorityList("SERVICE"));
    interceptor.setPrincipalResolver(request -> self);
    // Token bị trả 401 thì bỏ, lần gọi sau xin token mới.
    interceptor.setAuthorizationFailureHandler(
        OAuth2ClientHttpRequestInterceptor.authorizationFailureHandler(clients));
    return interceptor;
  }

  private static JdkClientHttpRequestFactory requests() {
    var factory =
        new JdkClientHttpRequestFactory(
            HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(1))
                .build());
    factory.setReadTimeout(Duration.ofSeconds(2));
    return factory;
  }
}
