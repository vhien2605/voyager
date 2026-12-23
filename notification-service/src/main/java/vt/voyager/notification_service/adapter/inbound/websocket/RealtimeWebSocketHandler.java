package vt.voyager.notification_service.adapter.inbound.websocket;

import vt.voyager.notification_service.adapter.inbound.facade.RealtimeFacade;
import vt.voyager.notification_service.domain.value.LoginSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PongMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/** Tin chỉ đi từ server xuống; chữ client gửi lên bị bỏ qua. */
@Component
@RequiredArgsConstructor
public class RealtimeWebSocketHandler extends TextWebSocketHandler {
  private static final String CHANNEL = WebSocketChannel.class.getName();

  private final RealtimeFacade realtime;

  @Override
  public void afterConnectionEstablished(WebSocketSession socket) {
    var channel = new WebSocketChannel(socket);
    socket.getAttributes().put(CHANNEL, channel);
    realtime.connect(login(socket), channel);
  }

  @Override
  protected void handlePongMessage(WebSocketSession socket, PongMessage message) {
    channel(socket).pong();
  }

  @Override
  public void afterConnectionClosed(WebSocketSession socket, CloseStatus status) {
    channel(socket).stop();
    realtime.disconnect(login(socket), socket.getId());
  }

  private static WebSocketChannel channel(WebSocketSession socket) {
    return (WebSocketChannel) socket.getAttributes().get(CHANNEL);
  }

  private static LoginSession login(WebSocketSession socket) {
    return (LoginSession) socket.getAttributes().get(TicketHandshakeInterceptor.SESSION);
  }
}
