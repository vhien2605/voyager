package vt.voyager.api_gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.Exceptions;
import reactor.core.publisher.Mono;

/** Hai nhánh mà test qua cả gateway không chạm tới: response đã gửi, và log sau khoảng im lặng. */
@ExtendWith(OutputCaptureExtension.class)
class DownstreamUnavailableFilterTest {

  private static final String WARNING = "Không gọi được place-service";

  private final DownstreamUnavailableFilter filter = new DownstreamUnavailableFilter();

  @Test
  void leavesTheErrorAloneWhenTheResponseIsAlreadyCommitted(CapturedOutput output) {
    var exchange = exchange();
    GatewayFilterChain chain =
        ex -> ex.getResponse().setComplete().then(Mono.error(new IOException("reset")));

    assertThatThrownBy(() -> filter.filter(exchange, chain).block())
        .satisfies(error -> assertThat(Exceptions.unwrap(error)).isInstanceOf(IOException.class));
    assertThat(exchange.getResponse().getStatusCode()).isNotEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    assertThat(output).doesNotContain(WARNING);
  }

  @Test
  void logsTheServiceAgainOnceTheQuietPeriodHasPassed(CapturedOutput output) throws Exception {
    refused();
    refused();
    assertThat(warnings(output)).isEqualTo(1);

    Thread.sleep(5_100);
    refused();

    assertThat(warnings(output)).isEqualTo(2);
  }

  private void refused() {
    var exchange = exchange();
    filter.filter(exchange, ex -> Mono.error(new IOException("refused"))).block();
    assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
  }

  private static long warnings(CapturedOutput output) {
    return output.getAll().lines().filter(line -> line.contains(WARNING)).count();
  }

  private static MockServerWebExchange exchange() {
    var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/places"));
    Route route =
        Route.async().id("place-service").uri("lb://place-service").predicate(ex -> true).build();
    exchange.getAttributes().put(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR, route);
    return exchange;
  }
}
