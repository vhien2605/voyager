package vt.voyager.community_service.adapter.inbound.restful.filter;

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
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import vt.voyager.community_service.adapter.inbound.facade.SessionFacade;
import vt.voyager.community_service.adapter.inbound.restful.ProblemWriter;
import vt.voyager.community_service.domain.exception.RevocationUnavailableException;

/**
 * Không là Spring bean: chỉ gắn vào security filter chain. Đường {@code strict} không cho qua khi
 * không hỏi được danh sách thu hồi, vì không biết vai trò còn hiệu lực hay không: trả 503.
 */
@RequiredArgsConstructor
public class TokenRevocationFilter extends OncePerRequestFilter {
  private final SessionFacade sessions;
  private final RequestMatcher strict;

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    if (SecurityContextHolder.getContext().getAuthentication()
        instanceof JwtAuthenticationToken authentication) {
      var jwt = authentication.getToken();
      boolean revoked;
      try {
        revoked =
            sessions.isRevoked(
                UUID.fromString(jwt.getSubject()),
                jwt.getClaimAsString("sid"),
                jwt.getIssuedAt() == null ? Instant.EPOCH : jwt.getIssuedAt(),
                strict.matches(request));
      } catch (RevocationUnavailableException e) {
        SecurityContextHolder.clearContext();
        ProblemWriter.write(response, 503, "DEPENDENCY_UNAVAILABLE");
        return;
      }
      if (revoked) {
        SecurityContextHolder.clearContext();
        ProblemWriter.write(response, 401, "UNAUTHENTICATED");
        return;
      }
    }
    chain.doFilter(request, response);
  }
}
