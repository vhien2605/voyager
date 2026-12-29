package vt.voyager.notification_service.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.notification_service.adapter.inbound.restful.dto.response.BellResponse;
import vt.voyager.notification_service.application.dto.BellResult;
import vt.voyager.notification_service.application.port.inbound.BellPort;

@Component
@RequiredArgsConstructor
public class NotificationFacade {
  private final BellPort bell;
  private final TransactionTemplate transactions;
  private final RealtimeFacade realtime;

  /** Không mở giao dịch: trong lúc chờ user-service trả tên thì không giữ kết nối database. */
  public BellResponse open(UUID me, Long cursor, int size) {
    var found = bell.open(me, cursor, size);
    return new BellResponse(
        found.items().stream().map(it -> line(it, null)).toList(), found.nextCursor());
  }

  /** Một dòng của chuông, dùng chung cho REST và tin đẩy. */
  static BellResponse.Line line(BellResult.Line it, Boolean merged) {
    return new BellResponse.Line(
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
                        new BellResponse.AvatarResponse(person.url512(), person.url128())))
            .toList(),
        it.peopleCount(),
        it.position(),
        it.postId(),
        it.commentId(),
        it.contentKind(),
        it.contentAt(),
        it.placeId(),
        it.placeName(),
        merged);
  }

  public int unreadCount(UUID me) {
    return bell.unreadCount(me);
  }

  /** Đẩy số chưa đọc sau khi commit, để mọi tab khớp nhau. */
  public void read(UUID me, long id) {
    transactions.executeWithoutResult(status -> bell.read(me, id));
    realtime.unreadChanged(me);
  }

  public void readUpTo(UUID me, long id) {
    transactions.executeWithoutResult(status -> bell.readUpTo(me, id));
    realtime.unreadChanged(me);
  }

  @Transactional
  public void purge() {
    bell.purge();
  }
}
