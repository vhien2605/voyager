package vt.voyager.notification_service.adapter.inbound.restful.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;
import vt.voyager.notification_service.adapter.inbound.facade.SessionFacade;
import vt.voyager.notification_service.adapter.inbound.restful.ProblemWriter;

/** Không là Spring bean: chỉ gắn vào security filter chain. */
@RequiredArgsConstructor
public class TokenRevocationFilter extends OncePerRequestFilter {
  private final SessionFacade sessions;

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    if (SecurityContextHolder.getContext().getAuthentication()
        instanceof JwtAuthenticationToken authentication) {
      var jwt = authentication.getToken();
      if (sessions.isRevoked(
          UUID.fromString(jwt.getSubject()),
          jwt.getClaimAsString("sid"),
          jwt.getIssuedAt() == null ? Instant.EPOCH : jwt.getIssuedAt())) {
        SecurityContextHolder.clearContext();
        ProblemWriter.write(response, 401, "UNAUTHENTICATED");
        return;
      }
    }
    chain.doFilter(request, response);
  }
}
