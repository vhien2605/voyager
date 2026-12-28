package vt.voyager.place_service.adapter.configuration;

import jakarta.servlet.DispatcherType;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import vt.voyager.place_service.adapter.inbound.facade.SessionFacade;
import vt.voyager.place_service.adapter.inbound.restful.ProblemWriter;
import vt.voyager.place_service.adapter.inbound.restful.filter.TokenRevocationFilter;

/** Hai chuỗi (ADR-003): đánh giá cần JWT; phần còn lại của place-service không đọc token. */
@Configuration
public class SecurityConfig {
  private static final String REVIEWS = "/api/reviews/**";
  private static final String MODERATION = "/api/moderation/reviews/**";

  @Bean
  @Order(1)
  SecurityFilterChain reviewSecurity(HttpSecurity http, SessionFacade sessions) throws Exception {
    AuthenticationEntryPoint unauthenticated =
        (request, response, exception) -> ProblemWriter.write(response, 401, "UNAUTHENTICATED");
    var converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(SecurityConfig::realmRoles);
    return http.securityMatcher(REVIEWS, MODERATION)
        .csrf(csrf -> csrf.disable())
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            auth ->
                auth.dispatcherTypeMatchers(DispatcherType.ERROR)
                    .permitAll()
                    .requestMatchers(MODERATION)
                    .hasAnyRole("MODERATOR", "ADMIN", "SUPER_ADMIN")
                    .anyRequest()
                    .hasRole("USER"))
        .exceptionHandling(
            e ->
                e.authenticationEntryPoint(unauthenticated)
                    .accessDeniedHandler(
                        (req, res, ex) -> ProblemWriter.write(res, 403, "FORBIDDEN")))
        .oauth2ResourceServer(
            rs ->
                rs.jwt(jwt -> jwt.jwtAuthenticationConverter(converter))
                    .authenticationEntryPoint(unauthenticated))
        .addFilterAfter(
            new TokenRevocationFilter(
                sessions, PathPatternRequestMatcher.withDefaults().matcher(MODERATION)),
            BearerTokenAuthenticationFilter.class)
        .build();
  }

  /**
   * Danh mục công khai và {@code /internal/**} (do InternalTokenFilter giữ) như trước khi có bảo
   * mật: không đọc token, không thêm header, không CSRF.
   */
  @Bean
  @Order(2)
  SecurityFilterChain openSecurity(HttpSecurity http) throws Exception {
    return http.csrf(csrf -> csrf.disable())
        .headers(headers -> headers.disable())
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .requestCache(cache -> cache.disable())
        .logout(logout -> logout.disable())
        .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
        .build();
  }

  private static List<GrantedAuthority> realmRoles(Jwt jwt) {
    Map<String, Object> access = jwt.getClaimAsMap("realm_access");
    if (access == null || !(access.get("roles") instanceof List<?> roles)) {
      return List.of();
    }
    return roles.stream()
        .<GrantedAuthority>map(role -> new SimpleGrantedAuthority("ROLE_" + role))
        .toList();
  }
}
