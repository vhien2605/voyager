package vt.voyager.trip_service.adapter.configuration;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.cloud.client.loadbalancer.BlockingLoadBalancerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Client HTTP có timeout; tên máy trong URL là tên service trên Eureka. */
@Configuration
public class HttpConfig {
  private static final Duration PLACE_TIMEOUT = Duration.ofSeconds(2);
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

  /** OSRM tự host: địa chỉ thật trong cấu hình, không qua Eureka. */
  @Bean
  RestClient osrm() {
    return RestClient.builder().requestFactory(requests(OSRM_TIMEOUT)).build();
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
