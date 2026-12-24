package vt.voyager.notification_service.adapter.outbound.client;

import vt.voyager.notification_service.domain.port.ClientChannel;
import vt.voyager.notification_service.domain.port.PushPort;
import vt.voyager.notification_service.domain.value.CloseReason;
import vt.voyager.notification_service.domain.value.ConnectionLimit;
import vt.voyager.notification_service.domain.value.ConnectionRef;
import vt.voyager.notification_service.domain.value.LoginSession;
import vt.voyager.notification_service.domain.value.PushMessage;
import vt.voyager.notification_service.domain.value.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Kết nối giữ trong bộ nhớ: service chỉ chạy một instance (ADR-001). */
@Component
@RequiredArgsConstructor
public class InMemoryPushAdapter implements PushPort {
  private record Entry(LoginSession session, ClientChannel channel) {}

  private record Envelope(int v, String type, String id, Instant at, Object data) {}

  private final JsonMapper json;

  /** Chỉ sửa map bên trong khi đang ở trong compute của người đó. */
  private final Map<UserId, Map<String, Entry>> users = new ConcurrentHashMap<>();

  @Override
  public boolean add(LoginSession session, ClientChannel channel) {
    var entry = new Entry(session, channel);
    var after =
        users.compute(
            session.userId(),
            (user, open) -> {
              var channels = open == null ? new ConcurrentHashMap<String, Entry>() : open;
              if (ConnectionLimit.allows(channels.size())) {
                channels.put(channel.id(), entry);
              }
              return channels;
            });
    return after.get(channel.id()) == entry;
  }

  @Override
  public void remove(UserId user, String channelId) {
    users.computeIfPresent(
        user,
        (key, channels) -> {
          channels.remove(channelId);
          return channels.isEmpty() ? null : channels;
        });
  }

  @Override
  public boolean isConnected(UserId user) {
    return users.containsKey(user);
  }

  @Override
  public void send(UserId user, PushMessage message) {
    var channels = users.getOrDefault(user, Map.of()).values();
    if (channels.isEmpty()) {
      return;
    }
    // Mã hoá một lần cho mọi tab.
    String text = encode(message);
    channels.forEach(it -> it.channel().send(text));
  }

  @Override
  public void send(UserId user, String channelId, PushMessage message) {
    var entry = users.getOrDefault(user, Map.of()).get(channelId);
    if (entry != null) {
      entry.channel().send(encode(message));
    }
  }

  private String encode(PushMessage message) {
    return json.writeValueAsString(
        new Envelope(1, message.type(), message.id(), message.at(), message.data()));
  }

  @Override
  public List<ConnectionRef> connections() {
    return users.values().stream()
        .flatMap(channels -> channels.entrySet().stream())
        .map(it -> new ConnectionRef(it.getKey(), it.getValue().session()))
        .toList();
  }

  @Override
  public boolean ping(ConnectionRef connection) {
    return find(connection).map(it -> it.channel().ping()).orElse(true);
  }

  @Override
  public void close(ConnectionRef connection, CloseReason reason) {
    var found = find(connection);
    remove(connection.session().userId(), connection.channelId());
    found.ifPresent(it -> it.channel().close(reason));
  }

  private Optional<Entry> find(ConnectionRef connection) {
    return Optional.ofNullable(
        users.getOrDefault(connection.session().userId(), Map.of()).get(connection.channelId()));
  }
}
