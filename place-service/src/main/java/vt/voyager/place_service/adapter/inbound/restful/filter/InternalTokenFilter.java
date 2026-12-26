package vt.voyager.place_service.adapter.inbound.restful.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import vt.voyager.place_service.adapter.configuration.IngestProperties;

/**
 * Bảo vệ {@code /internal/**} bằng header {@code X-Internal-Token} (ADR-015, FR-014). Token cấu
 * hình rỗng hoặc ngắn hơn 32 ký tự thì mọi {@code /internal/**} trả 404. Không ghi token vào log.
 */
@Component
public class InternalTokenFilter extends OncePerRequestFilter {
  public static final String HEADER = "X-Internal-Token";

  private final byte[] token;

  public InternalTokenFilter(@Value("${voyager.ingest.admin-token:}") String adminToken) {
    String effective = IngestProperties.effectiveToken(adminToken);
    this.token = effective == null ? null : effective.getBytes(StandardCharsets.UTF_8);
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    String path = request.getRequestURI().substring(request.getContextPath().length());
    return !(path.equals("/internal") || path.startsWith("/internal/"));
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    if (token == null) {
      problem(response, HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy");
      return;
    }
    String given = request.getHeader(HEADER);
    if (given == null
        || !MessageDigest.isEqual(token, given.strip().getBytes(StandardCharsets.UTF_8))) {
      problem(response, HttpStatus.UNAUTHORIZED, "INVALID_INTERNAL_TOKEN", "Token nội bộ không hợp lệ");
      return;
    }
    chain.doFilter(request, response);
  }

  private static void problem(HttpServletResponse response, HttpStatus status, String code, String detail)
      throws IOException {
    response.setStatus(status.value());
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
    response
        .getWriter()
        .write(
            "{\"type\":\"about:blank\",\"title\":\"%s\",\"status\":%d,\"detail\":\"%s\",\"code\":\"%s\"}"
                .formatted(status.getReasonPhrase(), status.value(), detail, code));
  }
}
