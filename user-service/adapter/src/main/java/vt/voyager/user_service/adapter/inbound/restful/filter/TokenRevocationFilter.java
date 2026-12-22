package vt.voyager.user_service.adapter.inbound.restful.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.UUID;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;
import vt.voyager.user_service.adapter.inbound.facade.SessionFacade;
import vt.voyager.user_service.adapter.inbound.restful.ProblemWriter;
import vt.voyager.user_service.domain.exception.RevocationUnavailableException;

/** Không là Spring bean: chỉ gắn vào security filter chain. */
public class TokenRevocationFilter extends OncePerRequestFilter {
  private final SessionFacade sessions;

  public TokenRevocationFilter(SessionFacade sessions) {
    this.sessions = sessions;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    if (SecurityContextHolder.getContext().getAuthentication()
        instanceof JwtAuthenticationToken authentication) {
      var jwt = authentication.getToken();
      String path = request.getRequestURI();
      boolean sensitive = path.startsWith("/api/admin/") || path.startsWith("/api/ai/");
      try {
        if (sessions.isRevoked(
            UUID.fromString(jwt.getSubject()),
            jwt.getClaimAsString("sid"),
            jwt.getIssuedAt() == null ? Instant.EPOCH : jwt.getIssuedAt(),
            sensitive)) {
          SecurityContextHolder.clearContext();
          ProblemWriter.write(response, 401, "UNAUTHENTICATED");
          return;
        }
      } catch (RevocationUnavailableException e) {
        ProblemWriter.write(response, 503, "DEPENDENCY_UNAVAILABLE");
        return;
      }
    }
    chain.doFilter(request, response);
  }
}
