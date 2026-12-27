package vt.voyager.api_gateway;

import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.web.server.SecurityWebFiltersOrder;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatchers;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsConfigurationSource;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

@Configuration
public class SecurityConfig {

  /**
   * Danh mục Place đọc công khai (ADR-003): chỉ GET, không kiểm token. Token có gửi kèm cũng bị
   * route place-service bỏ đi, nên token rác hay đã thu hồi không đổi kết quả. Mọi method khác
   * rơi xuống chain mặc định và cần token.
   */
  @Bean
  @Order(Ordered.HIGHEST_PRECEDENCE)
  SecurityWebFilterChain publicPlaceReads(ServerHttpSecurity http) {
    return http.securityMatcher(
            ServerWebExchangeMatchers.pathMatchers(
                HttpMethod.GET, "/api/places", "/api/places/**"))
        .csrf(ServerHttpSecurity.CsrfSpec::disable)
        .cors(Customizer.withDefaults())
        .authorizeExchange(auth -> auth.anyExchange().permitAll())
        .requestCache(ServerHttpSecurity.RequestCacheSpec::disable)
        .securityContextRepository(
            NoOpServerSecurityContextRepository.getInstance())
        .build();
  }

  @Bean
  SecurityWebFilterChain gatewaySecurity(
      ServerHttpSecurity http, ReactiveStringRedisTemplate redis) {
    return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
        .cors(Customizer.withDefaults())
        .authorizeExchange(
            auth -> auth.pathMatchers("/ws").permitAll().anyExchange().authenticated())
        .oauth2ResourceServer(rs -> rs.jwt(Customizer.withDefaults()))
        .addFilterAfter(new TokenRevocationFilter(redis), SecurityWebFiltersOrder.AUTHENTICATION)
        .build();
  }

  @Bean
  CorsConfigurationSource corsConfigurationSource(@Value("${voyager.web-origin}") String origin) {
    var cors = new CorsConfiguration();
    cors.setAllowedOrigins(List.of(origin));
    cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE"));
    // trip-service: khoá lạc quan gửi If-Match và đọc ETag (trip-core ADR-028).
    cors.setAllowedHeaders(List.of("Authorization", "Content-Type", "If-Match"));
    cors.setExposedHeaders(List.of("ETag"));
    var source = new UrlBasedCorsConfigurationSource();
    source.registerCorsConfiguration("/**", cors);
    return source;
  }
}
