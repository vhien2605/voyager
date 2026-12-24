package vt.voyager.user_service.adapter.inbound.restful.filter;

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
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import vt.voyager.user_service.adapter.inbound.facade.SessionFacade;
import vt.voyager.user_service.adapter.inbound.restful.ProblemWriter;
import vt.voyager.user_service.domain.exception.RevocationUnavailableException;

/** Không là Spring bean: chỉ gắn vào security filter chain. */
@RequiredArgsConstructor
public class TokenRevocationFilter extends OncePerRequestFilter {
  /** Cùng cách so đường dẫn với phân quyền, nên %61dmin cũng là admin. */
  private static final RequestMatcher SENSITIVE =
      new OrRequestMatcher(
          PathPatternRequestMatcher.withDefaults().matcher("/api/admin/**"),
          PathPatternRequestMatcher.withDefaults().matcher("/api/ai/**"));

  private final SessionFacade sessions;

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    if (SecurityContextHolder.getContext().getAuthentication()
        instanceof JwtAuthenticationToken authentication) {
      var jwt = authentication.getToken();
      boolean sensitive = SENSITIVE.matches(request);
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
