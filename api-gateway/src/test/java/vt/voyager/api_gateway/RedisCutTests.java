package vt.voyager.api_gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Như {@link RedisDownTests}, nhưng kết nối đang dùng bị cắt và nối lại cũng bị cắt. */
class RedisCutTests extends RedisDownTests {

  private static final Set<Socket> OPEN = ConcurrentHashMap.newKeySet();
  private static volatile boolean cut;
  private static final ServerSocket PROXY = proxy();

  @DynamicPropertySource
  static void redis(DynamicPropertyRegistry registry) {
    registry.add("spring.data.redis.port", PROXY::getLocalPort);
  }

  @BeforeEach
  void cutTheConnectionInUse(@Autowired ReactiveStringRedisTemplate redis) {
    if (!cut) {
      assertThat(redis.hasKey("chưa có").block()).isFalse();
      cut = true;
      OPEN.forEach(RedisCutTests::reset);
    }
  }

  @Test
  void answersTheSameOnEveryRequestWhileRedisKeepsCutting() throws Exception {
    String token = ApiGatewayApplicationTests.token();

    for (int i = 0; i < 10; i++) {
      assertThat(status("GET", "/api/users/me", token)).isEqualTo(200);
      assertThat(status("GET", "/api/admin/users", token)).isEqualTo(503);
    }
  }

  private static ServerSocket proxy() {
    try {
      var server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
      Thread.ofVirtual().start(() -> forward(server));
      return server;
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  private static void forward(ServerSocket server) {
    var redis = ApiGatewayApplicationTests.REDIS;
    while (true) {
      try {
        var near = server.accept();
        if (cut) {
          // Cắt sau khi client đã gửi lời chào: từ đó Lettuce trả lỗi mạng thô cho mọi lệnh mới.
          near.getInputStream().read();
          reset(near);
          continue;
        }
        var far = new Socket(redis.getHost(), redis.getMappedPort(6379));
        OPEN.add(near);
        Thread.ofVirtual().start(() -> copy(near, far));
        Thread.ofVirtual().start(() -> copy(far, near));
      } catch (IOException e) {
        return;
      }
    }
  }

  private static void copy(Socket from, Socket to) {
    try {
      from.getInputStream().transferTo(to.getOutputStream());
    } catch (IOException e) {
      // Một đầu đã bị cắt.
    }
  }

  /** Đóng với linger 0 là gửi RST. */
  private static void reset(Socket socket) {
    try {
      socket.setSoLinger(true, 0);
      socket.close();
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }
}
