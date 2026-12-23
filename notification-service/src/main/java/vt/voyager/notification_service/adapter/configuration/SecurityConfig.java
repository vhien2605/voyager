package vt.voyager.notification_service.adapter.configuration;

import jakarta.servlet.DispatcherType;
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
import vt.voyager.notification_service.adapter.inbound.facade.SessionFacade;
import vt.voyager.notification_service.adapter.inbound.restful.ProblemWriter;
import vt.voyager.notification_service.adapter.inbound.restful.filter.TokenRevocationFilter;

@Configuration
public class SecurityConfig {

  @Bean
  SecurityFilterChain apiSecurity(HttpSecurity http, SessionFacade sessions) throws Exception {
    AuthenticationEntryPoint unauthenticated =
        (request, response, exception) -> ProblemWriter.write(response, 401, "UNAUTHENTICATED");
    var converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(SecurityConfig::realmRoles);
    return http.csrf(csrf -> csrf.disable())
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            auth ->
                auth.dispatcherTypeMatchers(DispatcherType.ERROR)
                    .permitAll()
                    // Vé và Origin được kiểm lúc bắt tay WebSocket.
                    .requestMatchers("/ws")
                    .permitAll()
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
            new TokenRevocationFilter(sessions), BearerTokenAuthenticationFilter.class)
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
