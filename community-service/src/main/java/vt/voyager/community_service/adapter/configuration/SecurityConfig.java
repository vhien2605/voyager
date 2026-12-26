package vt.voyager.community_service.adapter.configuration;

import jakarta.servlet.DispatcherType;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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
import vt.voyager.community_service.adapter.inbound.facade.SessionFacade;
import vt.voyager.community_service.adapter.inbound.restful.ProblemWriter;
import vt.voyager.community_service.adapter.inbound.restful.filter.TokenRevocationFilter;

@Configuration
public class SecurityConfig {
  private static final String MODERATION = "/api/moderation/**";

  @Bean
  SecurityFilterChain apiSecurity(HttpSecurity http, SessionFacade sessions) throws Exception {
    AuthenticationEntryPoint unauthenticated =
        (request, response, exception) -> ProblemWriter.write(response, 401, "UNAUTHENTICATED");
    var converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(SecurityConfig::authorities);
    return http.csrf(csrf -> csrf.disable())
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            auth ->
                auth.dispatcherTypeMatchers(DispatcherType.ERROR)
                    .permitAll()
                    // Kiểm duyệt: MODERATOR trở lên.
                    .requestMatchers(MODERATION)
                    .hasAnyRole("MODERATOR", "ADMIN", "SUPER_ADMIN")
                    // Nội dung để lập chỉ mục, chỉ recommend-service: messaging-service không vào được.
                    .requestMatchers("/internal/posts/copies", "/internal/hashtags/activity")
                    .hasAuthority("SCOPE_posts.index.read")
                    .requestMatchers("/internal/**")
                    .hasAuthority("SCOPE_posts.internal.read")
                    .requestMatchers("/api/**")
                    .hasRole("USER")
                    .anyRequest()
                    .denyAll())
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

  /** Role của realm cho User, scope cho bên gọi bằng client credentials. */
  private static List<GrantedAuthority> authorities(Jwt jwt) {
    var authorities = new ArrayList<GrantedAuthority>(realmRoles(jwt));
    String scope = jwt.getClaimAsString("scope");
    if (scope != null) {
      for (String name : scope.split(" ")) {
        authorities.add(new SimpleGrantedAuthority("SCOPE_" + name));
      }
    }
    return authorities;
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
