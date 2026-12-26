package vt.voyager.notification_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.cloud.loadbalancer.cache.LoadBalancerCacheProperties;
import org.springframework.cloud.netflix.eureka.EurekaClientConfigBean;
import org.springframework.core.env.Environment;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vt.voyager.notification_service.domain.exception.DirectoryUnavailableException;
import vt.voyager.notification_service.domain.port.FriendsPort;
import vt.voyager.notification_service.domain.port.UserDirectoryPort;
import vt.voyager.notification_service.domain.value.UserId;

/** Token client credentials gọi API nội bộ của user-service. */
class ServiceTokenIntegrationTest extends ApiTestSupport {
  @Autowired FriendsPort friends;
  @Autowired UserDirectoryPort directory;

  /** USERS dùng chung mọi lớp: độ trễ lớp trước để lại không được lọt vào đây. */
  @BeforeEach
  @AfterEach
  void recover() {
    USERS.rejections.set(0);
    USERS.tokenDown = false;
    USERS.tokenDelayMillis = 0;
    USERS.down = false;
    USERS.summaryDelayMillis = 0;
    USERS.friendDelayMillis = 0;
  }

  /** user-service khởi động lại thì tên, ảnh và chấm online phải về sớm. */
  @Test
  void learnsOfANewInstanceWithinSeconds(
      @Autowired Environment environment, @Autowired LoadBalancerCacheProperties cache) {
    // Eureka tắt trong test nên không có bean; bind cấu hình thật vào đúng lớp của Spring.
    var eureka =
        Binder.get(environment)
            .bind("eureka.client", Bindable.ofInstance(new EurekaClientConfigBean()))
            .get();

    assertThat(eureka.getRegistryFetchIntervalSeconds()).isEqualTo(5);
    assertThat(cache.getTtl()).isEqualTo(Duration.ofSeconds(5));
  }

  @Test
  void aTokenRejectedWith401IsDroppedSoTheNextCallRecovers() {
    ask();
    int issued = USERS.tokens.get();
    USERS.rejections.set(1);

    assertThatThrownBy(this::ask).isInstanceOf(DirectoryUnavailableException.class);
    ask();

    assertThat(USERS.tokens.get()).isEqualTo(issued + 1);
  }

  @Test
  void aHundredCallersOnAnEmptyCacheAskForOneToken() throws Exception {
    for (int round = 0; round < 5; round++) {
      dropToken();
      int issued = USERS.tokens.get();
      USERS.tokenDelayMillis = 200;
      List<Callable<Object>> calls =
          IntStream.range(0, 100)
              .<Callable<Object>>mapToObj(
                  i -> () -> directory.find(List.of(new UserId(UUID.randomUUID()))))
              .toList();

      together(calls);

      assertThat(USERS.tokens.get() - issued).as("vòng " + round).isEqualTo(1);
    }
  }

  @Test
  void aTokenEndpointThatFailsOrHangsMeansTheDirectoryIsUnavailable() {
    dropToken();
    USERS.tokenDown = true;
    assertThatThrownBy(this::ask).isInstanceOf(DirectoryUnavailableException.class);

    USERS.tokenDown = false;
    USERS.tokenDelayMillis = 6000;
    long started = System.nanoTime();
    assertThatThrownBy(this::ask).isInstanceOf(DirectoryUnavailableException.class);
    // Chờ đọc 2 giây cho cả lời gọi lấy token.
    assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(4));

    USERS.tokenDelayMillis = 0;
    ask();
  }

  @Test
  void callersBehindAHangingTokenEndpointAllGiveUpSoon(@Autowired RestClient userService)
      throws Exception {
    dropToken();
    USERS.tokenDelayMillis = 6000;
    List<Callable<Boolean>> calls =
        IntStream.range(0, 20)
            .<Callable<Boolean>>mapToObj(
                i ->
                    () -> {
                      try {
                        userService.get().uri("http://user-service/internal/x").retrieve()
                            .toBodilessEntity();
                        return false;
                      } catch (RestClientException | OAuth2AuthorizationException e) {
                        return true;
                      }
                    })
            .toList();
    long started = System.nanoTime();

    assertThat(together(calls)).containsOnly(true);

    assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(6));
  }

  @Test
  void atMostEightSummaryCallsRunAtOnce() throws Exception {
    // Lời gọi bị treo từ lớp trước còn nằm ở máy chủ giả thì chờ chúng xong rồi mới đếm.
    var limit = System.nanoTime() + Duration.ofSeconds(40).toNanos();
    while (USERS.summaryInFlight.get() > 0 && System.nanoTime() < limit) {
      Thread.sleep(100);
    }
    ask();
    USERS.maxSummaryInFlight.set(0);
    USERS.summaryDelayMillis = 100;
    List<Callable<Object>> calls =
        IntStream.range(0, 40)
            .<Callable<Object>>mapToObj(
                i -> () -> directory.find(List.of(new UserId(UUID.randomUUID()))))
            .toList();

    together(calls);

    assertThat(USERS.maxSummaryInFlight.get()).isBetween(1, 8);
  }

  @Test
  void callersForFriendsBehindAHangingUserServiceAllGiveUpSoon() throws Exception {
    ask();
    USERS.friendDelayMillis = 5000;
    List<Callable<Boolean>> calls =
        IntStream.range(0, 40)
            .<Callable<Boolean>>mapToObj(
                i ->
                    () -> {
                      try {
                        ask();
                        return false;
                      } catch (DirectoryUnavailableException e) {
                        return true;
                      }
                    })
            .toList();
    long started = System.nanoTime();

    assertThat(together(calls)).containsOnly(true);

    assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(6));
  }

  @Test
  void theOauth2ClientAddsNoLoginPage() {
    assertThat(call("GET", "/login", null).statusCode()).isEqualTo(401);
    assertThat(call("GET", "/oauth2/authorization/keycloak", null).statusCode()).isEqualTo(401);
  }

  /** Người mới mỗi lần nên luôn phải gọi user-service. */
  private void ask() {
    friends.friendsOf(new UserId(UUID.randomUUID()));
  }

  private void dropToken() {
    USERS.rejections.set(1);
    assertThatThrownBy(this::ask).isInstanceOf(DirectoryUnavailableException.class);
  }
}
