package vt.voyager.recommend_service.adapter.configuration;

import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import vt.voyager.recommend_service.adapter.inbound.restful.ProblemWriter;

/** Chỉ có API nội bộ: quyền là scope của tài khoản dịch vụ, role của người dùng không mở được gì. */
@Configuration
public class SecurityConfig {

  @Bean
  SecurityFilterChain apiSecurity(HttpSecurity http) throws Exception {
    AuthenticationEntryPoint unauthenticated =
        (request, response, exception) -> ProblemWriter.write(response, 401, "UNAUTHENTICATED");
    return http.csrf(csrf -> csrf.disable())
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            auth ->
                auth.dispatcherTypeMatchers(DispatcherType.ERROR)
                    .permitAll()
                    .requestMatchers("/internal/search/**", "/internal/recommendations/**")
                    .hasAuthority("SCOPE_search.internal.read")
                    .anyRequest()
                    .denyAll())
        .exceptionHandling(
            e ->
                e.authenticationEntryPoint(unauthenticated)
                    .accessDeniedHandler(
                        (req, res, ex) -> ProblemWriter.write(res, 403, "FORBIDDEN")))
        .oauth2ResourceServer(
            rs -> rs.jwt(jwt -> {}).authenticationEntryPoint(unauthenticated))
        .build();
  }
}
