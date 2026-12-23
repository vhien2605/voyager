package vt.voyager.notification_service.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vt.voyager.notification_service.adapter.inbound.restful.dto.response.BellResponse;
import vt.voyager.notification_service.application.port.inbound.BellPort;

@Component
@RequiredArgsConstructor
public class NotificationFacade {
  private final BellPort bell;

  /** Không mở giao dịch: trong lúc chờ user-service trả tên thì không giữ kết nối database. */
  public BellResponse open(UUID me, Long cursor, int size) {
    var found = bell.open(me, cursor, size);
    return new BellResponse(
        found.items().stream()
            .map(
                it ->
                    new BellResponse.Line(
                        it.id(),
                        it.kind(),
                        it.createdAt(),
                        it.read(),
                        it.people().stream()
                            .map(
                                person ->
                                    new BellResponse.PersonResponse(
                                        person.userId().value(),
                                        person.username(),
                                        person.displayName(),
                                        new BellResponse.AvatarResponse(
                                            person.url512(), person.url128())))
                            .toList(),
                        it.peopleCount()))
            .toList(),
        found.nextCursor());
  }

  public int unreadCount(UUID me) {
    return bell.unreadCount(me);
  }

  @Transactional
  public void read(UUID me, long id) {
    bell.read(me, id);
  }

  @Transactional
  public void readUpTo(UUID me, long id) {
    bell.readUpTo(me, id);
  }

  @Transactional
  public void purge() {
    bell.purge();
  }
}
