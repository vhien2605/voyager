package vt.voyager.notification_service.adapter.inbound.websocket;

import vt.voyager.notification_service.adapter.inbound.facade.RealtimeFacade;
import vt.voyager.notification_service.domain.exception.RevocationUnavailableException;
import vt.voyager.notification_service.domain.exception.TicketStoreUnavailableException;
import vt.voyager.notification_service.domain.value.LoginSession;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

/** Kiểm Origin trước, rồi đổi vé. Không ghi vé vào log. */
@Component
@RequiredArgsConstructor
public class TicketHandshakeInterceptor implements HandshakeInterceptor {
  static final String SESSION = LoginSession.class.getName();

  private final RealtimeFacade realtime;

  @Value("${voyager.web-origin}")
  private String webOrigin;

  @Override
  public boolean beforeHandshake(
      ServerHttpRequest request,
      ServerHttpResponse response,
      WebSocketHandler handler,
      Map<String, Object> attributes) {
    if (!webOrigin.equals(request.getHeaders().getOrigin())) {
      return refuse(response, HttpStatus.FORBIDDEN);
    }
    String ticket =
        UriComponentsBuilder.fromUri(request.getURI()).build().getQueryParams().getFirst("ticket");
    try {
      var session = ticket == null ? null : realtime.redeem(ticket).orElse(null);
      if (session == null) {
        return refuse(response, HttpStatus.UNAUTHORIZED);
      }
      attributes.put(SESSION, session);
      return true;
    } catch (TicketStoreUnavailableException | RevocationUnavailableException e) {
      return refuse(response, HttpStatus.SERVICE_UNAVAILABLE);
    }
  }

  @Override
  public void afterHandshake(
      ServerHttpRequest request,
      ServerHttpResponse response,
      WebSocketHandler handler,
      Exception exception) {
    // Không có gì phải dọn.
  }

  private static boolean refuse(ServerHttpResponse response, HttpStatus status) {
    response.setStatusCode(status);
    return false;
  }
}
