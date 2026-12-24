package vt.voyager.notification_service.adapter.configuration;

import vt.voyager.notification_service.adapter.inbound.websocket.RealtimeWebSocketHandler;
import vt.voyager.notification_service.adapter.inbound.websocket.TicketHandshakeInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
@RequiredArgsConstructor
public class WebSocketConfig implements WebSocketConfigurer {
  private final RealtimeWebSocketHandler handler;
  private final TicketHandshakeInterceptor tickets;

  @Value("${voyager.web-origin}")
  private String webOrigin;

  @Override
  public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
    registry.addHandler(handler, "/ws").addInterceptors(tickets).setAllowedOrigins(webOrigin);
  }
}
