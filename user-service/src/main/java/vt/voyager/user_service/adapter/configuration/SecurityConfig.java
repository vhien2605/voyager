package vt.voyager.user_service.adapter.configuration;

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
import vt.voyager.user_service.adapter.inbound.facade.SessionFacade;
import vt.voyager.user_service.adapter.inbound.restful.ProblemWriter;
import vt.voyager.user_service.adapter.inbound.restful.filter.TokenRevocationFilter;

@Configuration
public class SecurityConfig {

  @Bean
  SecurityFilterChain apiSecurity(HttpSecurity http, SessionFacade sessions) throws Exception {
    var converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(SecurityConfig::authorities);
    return http.csrf(csrf -> csrf.disable())
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            auth ->
                auth.dispatcherTypeMatchers(DispatcherType.ERROR)
                    .permitAll()
                    .requestMatchers("/api/ai/**")
                    .hasAuthority("SCOPE_profile.ai.read")
                    .requestMatchers("/internal/users/*/feed-profile")
                    .hasAuthority("SCOPE_profile.internal.read")
                    .requestMatchers("/internal/users/copies")
                    .hasAuthority("SCOPE_users.index.read")
                    .requestMatchers("/internal/**")
                    .hasAuthority("SCOPE_social.internal.read")
                    .requestMatchers("/api/**")
                    .hasRole("USER")
                    .anyRequest()
                    .denyAll())
        .exceptionHandling(
            e ->
                e.authenticationEntryPoint(problem(401, "UNAUTHENTICATED"))
                    .accessDeniedHandler(
                    (req, res, ex) -> ProblemWriter.write(res, 403, "FORBIDDEN")))
        .oauth2ResourceServer(
            rs ->
                rs.jwt(jwt -> jwt.jwtAuthenticationConverter(converter))
                    .authenticationEntryPoint(problem(401, "UNAUTHENTICATED")))
        .addFilterAfter(
            new TokenRevocationFilter(sessions), BearerTokenAuthenticationFilter.class)
        .build();
  }

  private static AuthenticationEntryPoint problem(int status, String code) {
    return (request, response, exception) -> ProblemWriter.write(response, status, code);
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
