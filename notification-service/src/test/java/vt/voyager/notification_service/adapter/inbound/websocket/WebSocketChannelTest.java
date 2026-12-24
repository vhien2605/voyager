package vt.voyager.notification_service.adapter.inbound.websocket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.notification_service.adapter.outbound.client.InMemoryPushAdapter;
import vt.voyager.notification_service.domain.value.LoginSession;
import vt.voyager.notification_service.domain.value.PushMessage;
import vt.voyager.notification_service.domain.value.UserId;

/** TC-021: client ngừng đọc bị đóng 1013 và không làm chậm người khác. */
class WebSocketChannelTest {

  @Test
  void aSlowClientIsClosedWithoutHoldingAnyoneUp() throws Exception {
    var push = new InMemoryPushAdapter(JsonMapper.builder().build());
    var unstuck = new CountDownLatch(1);
    var slow = session("slow");
    doAnswer(
            call -> {
              unstuck.await();
              return null;
            })
        .when(slow)
        .sendMessage(any());
    var received = new LinkedBlockingQueue<Object>();
    var fast = session("fast");
    doAnswer(call -> received.add(call.getArgument(0))).when(fast).sendMessage(any());
    var an = new LoginSession(new UserId(UUID.randomUUID()), "a", Instant.now());
    var binh = new LoginSession(new UserId(UUID.randomUUID()), "b", Instant.now());
    push.add(an, new WebSocketChannel(slow));
    push.add(binh, new WebSocketChannel(fast));
    var big = new PushMessage("1", "t", Instant.now(), "x".repeat(1024));

    var started = System.nanoTime();
    for (int i = 0; i < 100; i++) {
      push.send(an.userId(), big);
    }
    push.send(binh.userId(), big);

    assertThat(received.poll(2, TimeUnit.SECONDS)).isNotNull();
    assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(2));
    verify(slow, never()).close(any());

    unstuck.countDown();

    verify(slow, timeout(2000)).close(new CloseStatus(1013));
    // Chỉ tin đang gửi dở; phần còn trong hàng đợi bị bỏ.
    verify(slow, times(1)).sendMessage(any());
    verify(fast, never()).close(any());
  }

  /** Một tin lớn đang gửi dở không làm client chậm được giữ thêm quá hạn hàng đợi. */
  @Test
  void aSlowClientHoldingOneLargeMessageIsStillClosed() throws Exception {
    for (var next : List.of("x".repeat(70 * 1024), "x".repeat(33 * 1024))) {
      var unstuck = new CountDownLatch(1);
      var slow = session("slow");
      doAnswer(
              call -> {
                unstuck.await();
                return null;
              })
          .when(slow)
          .sendMessage(any());
      var channel = new WebSocketChannel(slow);

      channel.send("x".repeat(200 * 1024));
      channel.send(next);
      channel.send(next);
      unstuck.countDown();

      verify(slow, timeout(2000)).close(new CloseStatus(1013));
    }
  }

  @Test
  void largeMessagesSentOneAfterAnotherKeepTheClient() throws Exception {
    var sent = new LinkedBlockingQueue<Object>();
    var fast = session("fast");
    doAnswer(call -> sent.add(call.getArgument(0))).when(fast).sendMessage(any());
    var channel = new WebSocketChannel(fast);

    for (int i = 0; i < 3; i++) {
      channel.send("x".repeat(200 * 1024));
      assertThat(sent.poll(2, TimeUnit.SECONDS)).isNotNull();
      // Luồng gửi trả chỗ sau khi sendMessage xong.
      Thread.sleep(50);
    }

    verify(fast, never()).close(any());
  }

  @Test
  void aMessageOver256KilobytesClosesTheConnection() throws Exception {
    var session = session("big");

    new WebSocketChannel(session).send("x".repeat(256 * 1024 + 1));

    verify(session, timeout(2000)).close(new CloseStatus(1013));
    verify(session, never()).sendMessage(any());
  }

  private static WebSocketSession session(String id) {
    var session = mock(WebSocketSession.class);
    when(session.getId()).thenReturn(id);
    return session;
  }
}
