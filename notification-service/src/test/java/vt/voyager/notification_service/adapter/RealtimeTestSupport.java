package vt.voyager.notification_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import tools.jackson.databind.JsonNode;

/** Mở WebSocket thật bằng vé, như một tab trình duyệt. */
abstract class RealtimeTestSupport extends NotificationTestSupport {
  static final String WEB = "http://localhost:5173";
  private final List<Tab> tabs = new CopyOnWriteArrayList<>();

  @AfterEach
  void closeTabs() {
    tabs.forEach(tab -> tab.socket.abort());
  }

  String ticket(Member me) {
    var response = call("POST", "/api/notifications/ws-tickets", me.token());
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    return json.readTree(response.body()).get("ticket").asString();
  }

  Tab open(Member me) {
    return open(ticket(me), new Tab());
  }

  /** Tab không đọc gì từ socket, kể cả ping. */
  Tab openWithoutReading(Member me) {
    var tab = new Tab();
    tab.reading = false;
    return open(ticket(me), tab);
  }

  private Tab open(String ticket, Tab tab) {
    tab.socket = connect(ticket, WEB, tab).join();
    tabs.add(tab);
    return tab;
  }

  CompletableFuture<WebSocket> connect(String ticket, String origin, Tab tab) {
    return http.newWebSocketBuilder()
        .header("Origin", origin)
        .buildAsync(URI.create("ws://localhost:" + port + "/ws?ticket=" + ticket), tab);
  }

  /** Mã HTTP khi xin mở kết nối, 101 là mở được. */
  int handshake(String ticket, String origin) {
    var tab = new Tab();
    try {
      tab.socket = connect(ticket, origin, tab).join();
      tabs.add(tab);
      return 101;
    } catch (CompletionException e) {
      return ((WebSocketHandshakeException) e.getCause()).getResponse().statusCode();
    }
  }

  Member otherSession(Member me, String sessionId) {
    return new Member(me.id(), sessionToken(me.id(), sessionId));
  }

  Member memberIn(String name, String sessionId) {
    var id = UUID.randomUUID();
    USERS.name(id, name);
    return new Member(id, sessionToken(id, sessionId));
  }

  class Tab implements WebSocket.Listener {
    WebSocket socket;
    boolean reading = true;
    final List<JsonNode> messages = new CopyOnWriteArrayList<>();
    final CompletableFuture<Integer> closed = new CompletableFuture<>();
    private final StringBuilder part = new StringBuilder();

    @Override
    public void onOpen(WebSocket socket) {
      if (reading) {
        socket.request(1);
      }
    }

    @Override
    public CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last) {
      part.append(data);
      if (last) {
        messages.add(json.readTree(part.toString()));
        part.setLength(0);
      }
      socket.request(1);
      return null;
    }

    @Override
    public CompletionStage<?> onClose(WebSocket socket, int code, String reason) {
      closed.complete(code);
      return null;
    }

    @Override
    public void onError(WebSocket socket, Throwable error) {
      closed.complete(1006);
    }

    List<JsonNode> of(String type) {
      return messages.stream().filter(it -> it.get("type").asString().equals(type)).toList();
    }

    List<Integer> unreadCounts() {
      return of("notification.unread").stream()
          .map(it -> it.get("data").get("count").asInt())
          .toList();
    }

    int closeCode(int seconds) throws Exception {
      return closed.get(seconds, TimeUnit.SECONDS);
    }
  }
}
