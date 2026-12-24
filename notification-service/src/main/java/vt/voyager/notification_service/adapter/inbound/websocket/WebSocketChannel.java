package vt.voyager.notification_service.adapter.inbound.websocket;

import vt.voyager.notification_service.domain.port.ClientChannel;
import vt.voyager.notification_service.domain.value.CloseReason;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.adapter.NativeWebSocketSession;

/**
 * Hàng đợi riêng và một virtual thread gửi dần cho mỗi kết nối, để người gọi không bao giờ phải
 * chờ một client chậm.
 */
public class WebSocketChannel implements ClientChannel {
  private static final int MAX_QUEUED_BYTES = 64 * 1024;
  /**
   * Hạn một tin, đủ cho presence.snapshot của khoảng 6.700 bạn online. Tin lớn hơn hạn hàng đợi
   * không tính vào hàng đợi nhưng mỗi kết nối chỉ giữ một tin như vậy. Gateway phải cho cùng cỡ.
   */
  private static final int MAX_MESSAGE_BYTES = 256 * 1024;
  private static final long SEND_TIMEOUT_MILLIS = 5000;

  private final WebSocketSession session;
  private final LinkedBlockingQueue<WebSocketMessage<?>> queue = new LinkedBlockingQueue<>();
  private final AtomicInteger queuedBytes = new AtomicInteger();
  /** Tin lớn đang chờ hoặc đang gửi. */
  private final AtomicReference<WebSocketMessage<?>> large = new AtomicReference<>();
  private final AtomicBoolean awaitingPong = new AtomicBoolean();
  private final AtomicReference<CloseStatus> closing = new AtomicReference<>();

  public WebSocketChannel(WebSocketSession session) {
    this.session = session;
    limitBlockingSend(session);
    Thread.ofVirtual().start(this::drain);
  }

  @Override
  public String id() {
    return session.getId();
  }

  @Override
  public void send(String message) {
    if (closing.get() != null) {
      return;
    }
    int size = message.getBytes(StandardCharsets.UTF_8).length;
    var text = new TextMessage(message);
    boolean fits =
        size > MAX_QUEUED_BYTES
            ? size <= MAX_MESSAGE_BYTES && large.compareAndSet(null, text)
            : queuedBytes.addAndGet(size) <= MAX_QUEUED_BYTES;
    if (fits) {
      queue.add(text);
    } else {
      close(CloseReason.TOO_SLOW);
    }
  }

  @Override
  public boolean ping() {
    if (!awaitingPong.compareAndSet(false, true)) {
      return false;
    }
    queue.add(new PingMessage());
    return true;
  }

  void pong() {
    awaitingPong.set(false);
  }

  @Override
  public void close(CloseReason reason) {
    close(new CloseStatus(reason.code()));
  }

  /** Kết nối đã đóng từ phía kia: chỉ cần dừng luồng gửi. */
  void stop() {
    close(CloseStatus.NORMAL);
  }

  private void close(CloseStatus status) {
    if (closing.compareAndSet(null, status)) {
      queue.clear();
      // Đánh thức luồng gửi.
      queue.add(new PingMessage());
    }
  }

  private void drain() {
    try {
      while (true) {
        var message = queue.take();
        if (closing.get() != null) {
          session.close(closing.get());
          return;
        }
        session.sendMessage(message);
        if (!large.compareAndSet(message, null) && message instanceof TextMessage text) {
          queuedBytes.addAndGet(-text.getPayloadLength());
        }
      }
    } catch (IOException | IllegalStateException e) {
      // Kết nối đã hỏng hoặc gửi quá hạn: đóng luôn.
      closing.compareAndSet(null, CloseStatus.SESSION_NOT_RELIABLE);
      try {
        session.close(closing.get());
      } catch (IOException | IllegalStateException ignored) {
        // Không còn gì để đóng.
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  /** Tomcat: gửi chặn quá hạn thì bỏ, không giữ luồng gửi mãi. */
  private static void limitBlockingSend(WebSocketSession session) {
    if (session instanceof NativeWebSocketSession socket
        && socket.getNativeSession(jakarta.websocket.Session.class)
            instanceof jakarta.websocket.Session standard) {
      standard
          .getUserProperties()
          .put("org.apache.tomcat.websocket.BLOCKING_SEND_TIMEOUT", SEND_TIMEOUT_MILLIS);
    }
  }
}
