package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.cloud.loadbalancer.cache.LoadBalancerCacheProperties;
import org.springframework.cloud.netflix.eureka.EurekaClientConfigBean;
import org.springframework.core.env.Environment;
import vt.voyager.community_service.domain.value.PostVisibility;

/** Token client credentials gọi API nội bộ của user-service. */
class ServiceTokenIntegrationTest extends PostTestSupport {
  private UUID post;

  @BeforeEach
  void friendsOnlyPost() {
    post = stored(member(), PostVisibility.FRIENDS);
  }

  @Test
  void callsCarryTheServiceTokenAndLearnOfANewInstanceWithinSeconds(
      @Autowired Environment environment, @Autowired LoadBalancerCacheProperties cache) {
    USERS.authorizations.clear();
    ask();

    assertThat(USERS.authorizations).isNotEmpty().containsOnly("Bearer service-token");
    var eureka =
        Binder.get(environment)
            .bind("eureka.client", Bindable.ofInstance(new EurekaClientConfigBean()))
            .get();
    assertThat(eureka.getRegistryFetchIntervalSeconds()).isEqualTo(5);
    assertThat(cache.getTtl()).isEqualTo(Duration.ofSeconds(5));
  }

  /** 403: token lấy trước khi Keycloak cấp thêm quyền. */
  @ParameterizedTest
  @ValueSource(ints = {401, 403})
  void aRejectedTokenIsDroppedSoTheNextCallRecovers(int status) {
    ask();
    int issued = USERS.tokens.get();
    USERS.rejection = status;
    USERS.rejections.set(1);

    assertThat(ask().statusCode()).isEqualTo(503);
    assertThat(ask().statusCode()).isEqualTo(404);

    assertThat(USERS.tokens.get()).isEqualTo(issued + 1);
  }

  @Test
  void manyCallersWithoutATokenAskForOne() throws Exception {
    for (int round = 0; round < 5; round++) {
      dropToken();
      int issued = USERS.tokens.get();
      USERS.tokenDelayMillis = 200;
      List<Callable<HttpResponse<String>>> calls =
          IntStream.range(0, 30)
              .<Callable<HttpResponse<String>>>mapToObj(i -> this::ask)
              .toList();

      together(calls);

      assertThat(USERS.tokens.get() - issued).as("vòng " + round).isEqualTo(1);
      USERS.tokenDelayMillis = 0;
    }
  }

  @Test
  void aTokenEndpointThatFailsOrHangsGives503WithinThreeSeconds() {
    dropToken();
    USERS.tokenDown = true;
    assertThat(ask().statusCode()).isEqualTo(503);

    USERS.tokenDown = false;
    USERS.tokenDelayMillis = 6000;
    long started = System.nanoTime();
    assertThat(ask().statusCode()).isEqualTo(503);
    assertThat(since(started)).isLessThan(Duration.ofSeconds(3));

    USERS.tokenDelayMillis = 0;
    assertThat(ask().statusCode()).isEqualTo(404);
  }

  /** Người xem mới mỗi lần nên luôn phải hỏi user-service: 404 (không phải bạn) là đã hỏi được. */
  private HttpResponse<String> ask() {
    return view(member(), post);
  }

  private void dropToken() {
    ask();
    USERS.rejections.set(1);
    assertThat(ask().statusCode()).isEqualTo(503);
  }
}
