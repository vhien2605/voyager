package vt.voyager.api_gateway;

import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import reactor.core.publisher.Mono;

/** Chặn phiên và User đã bị thu hồi (ADR-009). user-service kiểm lại cùng các khoá này. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
class TokenRevocationFilter implements WebFilter {

  /** So theo từng đoạn đã giải mã như bộ định tuyến, nên %61dmin cũng là admin. */
  private static final List<PathPattern> SENSITIVE =
      Stream.of("/api/admin/**", "/api/ai/**", "/api/users/me/logout")
          .map(PathPatternParser.defaultInstance::parse)
          .toList();
  private static final Logger LOG = LoggerFactory.getLogger(TokenRevocationFilter.class);

  private final ReactiveStringRedisTemplate redis;

  @Override
  public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
    return ReactiveSecurityContextHolder.getContext()
        .filter(context -> context.getAuthentication() instanceof JwtAuthenticationToken)
        .map(context -> ((JwtAuthenticationToken) context.getAuthentication()).getToken())
        .flatMap(jwt -> isRevoked(jwt).map(revoked -> revoked ? 401 : 200))
        .onErrorResume(DataAccessException.class, e -> Mono.just(whenUnavailable(exchange)))
        .defaultIfEmpty(200)
        .flatMap(status -> status == 200 ? chain.filter(exchange) : reject(exchange, status));
  }

  private Mono<Boolean> isRevoked(Jwt jwt) {
    String sessionId = jwt.getClaimAsString("sid");
    Instant issuedAt = jwt.getIssuedAt() == null ? Instant.EPOCH : jwt.getIssuedAt();
    Mono<Boolean> session =
        sessionId == null ? Mono.just(false) : redis.hasKey("revoked:sid:" + sessionId);
    return session.flatMap(
        revoked ->
            revoked
                ? Mono.just(true)
                : redis
                    .opsForValue()
                    .get("revoked:user:" + jwt.getSubject())
                    .map(since -> issuedAt.isBefore(Instant.parse(since)))
                    .defaultIfEmpty(false));
  }

  private static int whenUnavailable(ServerWebExchange exchange) {
    var path = exchange.getRequest().getPath().pathWithinApplication();
    if (SENSITIVE.stream().anyMatch(pattern -> pattern.matches(path))) {
      return 503;
    }
    LOG.warn("Không kiểm tra được thu hồi phiên, cho qua request thường");
    return 200;
  }

  private static Mono<Void> reject(ServerWebExchange exchange, int status) {
    var response = exchange.getResponse();
    response.setStatusCode(HttpStatus.valueOf(status));
    response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
    String code = status == 401 ? "UNAUTHENTICATED" : "DEPENDENCY_UNAVAILABLE";
    byte[] body = ("{\"status\":" + status + ",\"code\":\"" + code + "\"}").getBytes();
    return response.writeWith(Mono.just(response.bufferFactory().wrap(body)));
  }
}
