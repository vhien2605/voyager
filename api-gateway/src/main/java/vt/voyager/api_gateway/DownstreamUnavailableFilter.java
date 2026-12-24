package vt.voyager.api_gateway;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.NotFoundException;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/** Service phía sau không gọi được thì trả 503 và ghi một dòng ngắn, không stack trace. */
@Component
class DownstreamUnavailableFilter implements GlobalFilter, Ordered {

  private static final Logger LOG = LoggerFactory.getLogger(DownstreamUnavailableFilter.class);
  /** Mỗi service tối đa một dòng trong khoảng này. */
  private static final long QUIET_NANOS = Duration.ofSeconds(5).toNanos();

  private final Map<String, Long> lastLogged = new ConcurrentHashMap<>();

  /** Bọc ngoài mọi filter định tuyến. */
  @Override
  public int getOrder() {
    return Ordered.HIGHEST_PRECEDENCE;
  }

  @Override
  public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
    return chain
        .filter(exchange)
        .onErrorResume(
            // IOException: bị từ chối, đóng hoặc reset trước khi có response.
            // NotFoundException: registry không có instance.
            e ->
                (e instanceof IOException || e instanceof NotFoundException)
                    && !exchange.getResponse().isCommitted(),
            e -> {
              warn(exchange, e);
              return Problems.write(
                  exchange, HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE");
            });
  }

  /**
   * {@code lb:ws://x} là URI opaque nên không có host; phần sau {@code lb:} mới có. Không đọc được
   * thì dùng id của route, không để việc ghi log biến 503 thành 500.
   */
  private static String serviceOf(Route route) {
    URI uri = route.getUri();
    if (uri.isOpaque()) {
      uri = URI.create(uri.getRawSchemeSpecificPart());
    }
    return Objects.requireNonNullElse(uri.getHost(), route.getId());
  }

  /** Chỉ ghi tên service và loại lỗi: URL và message có thể chứa token hay ticket. */
  private void warn(ServerWebExchange exchange, Throwable error) {
    Route route = exchange.getRequiredAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
    String service = serviceOf(route);
    long now = System.nanoTime();
    var due = new boolean[1];
    lastLogged.compute(
        service,
        (key, last) -> {
          due[0] = last == null || now - last >= QUIET_NANOS;
          return due[0] ? now : last;
        });
    if (due[0]) {
      LOG.warn("Không gọi được {}: {}", service, error.getClass().getSimpleName());
    }
  }
}
