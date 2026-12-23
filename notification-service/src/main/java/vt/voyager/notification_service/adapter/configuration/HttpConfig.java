package vt.voyager.notification_service.adapter.configuration;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.cloud.client.loadbalancer.BlockingLoadBalancerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Chờ có hạn: user-service chậm thì chuông vẫn phải mở được. */
@Configuration
public class HttpConfig {

  @Bean
  RestClient plainHttp() {
    return RestClient.builder().requestFactory(requests()).build();
  }

  /** Tên máy trong URL là tên service trên Eureka. */
  @Bean
  RestClient userService(BlockingLoadBalancerInterceptor balancer) {
    return RestClient.builder().requestFactory(requests()).requestInterceptor(balancer).build();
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
