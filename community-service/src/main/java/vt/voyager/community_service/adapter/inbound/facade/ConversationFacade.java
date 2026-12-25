package vt.voyager.community_service.adapter.inbound.facade;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.ConversationPageResponse;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.ConversationResponse;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.MessagePageResponse;
import vt.voyager.community_service.application.dto.ConversationList;
import vt.voyager.community_service.application.port.inbound.ConversationPort;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.value.PageCursor;

@Component
@RequiredArgsConstructor
public class ConversationFacade {
  /** Đầu năm 10000: không giờ gửi thật nào tới đây. */
  private static final long MAX_MICROS = 253_402_300_800_000_000L;

  private final ConversationPort conversations;
  private final TransactionTemplate transactions;

  /** Chỉ bước tạo nằm trong giao dịch: hỏi user-service thì không giữ kết nối database. */
  public ConversationResponse openDirect(UUID me, UUID other) {
    var id =
        conversations
            .existingDirect(me, other)
            .orElseGet(
                () -> transactions.execute(status -> conversations.createDirect(me, other)));
    return view(me, id);
  }

  public ConversationResponse view(UUID me, UUID id) {
    var view = conversations.view(me, id);
    var it = view.conversation();
    return new ConversationResponse(
        it.id(),
        it.kind().name(),
        it.name(),
        it.version(),
        it.lastSeq(),
        view.canSend(),
        view.blockedByMe(),
        view.muted(),
        it.members().stream()
            .map(
                member -> {
                  var person = view.people().get(member.userId());
                  return new ConversationResponse.MemberResponse(
                      member.userId().value(),
                      person.username(),
                      person.displayName(),
                      new ConversationResponse.AvatarResponse(person.url512(), person.url128()),
                      member.role().name(),
                      member.deliveredSeq(),
                      member.readSeq());
                })
            .toList());
  }

  public ConversationPageResponse list(UUID me, String cursor, Integer size) {
    var list = conversations.list(me, cursor == null ? null : decode(cursor), size);
    return new ConversationPageResponse(
        list.items().stream().map(ConversationFacade::summary).toList(),
        list.next() == null ? null : encode(list.next()));
  }

  public int unreadCount(UUID me) {
    return conversations.unreadCount(me);
  }

  public void markRead(UUID me, UUID id, long seq) {
    conversations.markRead(me, id, seq);
  }

  public void mute(UUID me, UUID id, boolean muted) {
    transactions.executeWithoutResult(status -> conversations.mute(me, id, muted));
  }

  private static ConversationPageResponse.SummaryResponse summary(ConversationList.Item item) {
    var it = item.summary();
    var peer = item.peer();
    var last = it.lastMessage();
    return new ConversationPageResponse.SummaryResponse(
        it.id(),
        it.kind().name(),
        it.name(),
        peer == null
            ? null
            : new MessagePageResponse.PersonResponse(
                peer.userId().value(),
                peer.username(),
                peer.displayName(),
                new ConversationResponse.AvatarResponse(peer.url512(), peer.url128())),
        new ConversationPageResponse.LastMessageResponse(
            last.seq(),
            last.senderId().value(),
            last.kind().name(),
            last.text(),
            last.sentAt(),
            last.recalled(),
            it.attachment() == null ? null : it.attachment().name(),
            it.attachments()),
        it.unread(),
        it.muted());
  }

  // Con trỏ trang: base64 của "micro giây:id". Chỉ nhận đúng chuỗi mà encode sinh ra.
  private static String encode(PageCursor cursor) {
    long micros = ChronoUnit.MICROS.between(Instant.EPOCH, cursor.lastMessageAt());
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString((micros + ":" + cursor.id()).getBytes(StandardCharsets.US_ASCII));
  }

  private static PageCursor decode(String text) {
    try {
      var parts =
          new String(Base64.getUrlDecoder().decode(text), StandardCharsets.US_ASCII).split(":", 2);
      long micros = Long.parseLong(parts[0]);
      if (parts.length == 2 && micros >= 0 && micros < MAX_MICROS) {
        var cursor =
            new PageCursor(
                Instant.EPOCH.plus(micros, ChronoUnit.MICROS), UUID.fromString(parts[1]));
        if (encode(cursor).equals(text)) {
          return cursor;
        }
      }
    } catch (IllegalArgumentException e) {
      // Base64, số hoặc UUID sai dạng: rơi xuống lỗi chung.
    }
    throw new InvalidFieldException("cursor");
  }
}
