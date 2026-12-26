package vt.voyager.community_service.adapter.inbound.facade;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.ConversationResponse;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.MessagePageResponse;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.MessageResponse;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.SystemResponse;
import vt.voyager.community_service.application.dto.MessageView;
import vt.voyager.community_service.application.dto.SentMessage;
import vt.voyager.community_service.application.port.inbound.MessagePort;
import vt.voyager.community_service.domain.value.AttachmentKind;
import vt.voyager.community_service.domain.value.Person;
import vt.voyager.community_service.domain.value.SystemLine;
import vt.voyager.community_service.domain.value.UserId;

@Component
@RequiredArgsConstructor
public class MessageFacade {
  private final MessagePort messages;
  private final TransactionTemplate transactions;
  private final MediaLinks links;

  public record Sent(MessageResponse message, boolean created) {}

  /** Đếm giới hạn và hỏi Messageable trước, rồi mới mở giao dịch để ghi. */
  public Sent send(
      UUID me,
      UUID conversation,
      UUID clientMessageId,
      String text,
      Long replyToSeq,
      List<UUID> attachmentIds,
      UUID sharedPostId) {
    var check =
        messages.check(
            me, conversation, clientMessageId, text, replyToSeq, attachmentIds, sharedPostId);
    var sent =
        check.stored() != null
            ? new SentMessage(check.stored(), false)
            : transactions.execute(status -> messages.store(check.draft()));
    return new Sent(response(me, sent.message()), sent.created());
  }

  public MessagePageResponse page(
      UUID me, UUID conversation, Long before, Long after, Long around, Integer size) {
    var page = messages.page(me, conversation, before, after, around, size);
    return new MessagePageResponse(
        page.items().stream().map(it -> response(me, it)).toList(),
        page.people().stream().map(MessageFacade::person).toList(),
        page.lastSeq(),
        page.unreadCount());
  }

  public MessageResponse get(UUID me, UUID conversation, long seq) {
    return response(me, messages.get(me, conversation, seq));
  }

  public void recall(UUID me, UUID conversation, long seq) {
    transactions.executeWithoutResult(status -> messages.recall(me, conversation, seq));
  }

  private MessageResponse response(UUID me, MessageView it) {
    UUID sender = it.senderId().value();
    var quote = it.replyTo();
    return new MessageResponse(
        it.seq(),
        sender,
        it.kind().name(),
        it.text(),
        it.sentAt(),
        sender.equals(me) ? it.clientMessageId() : null,
        quote == null
            ? null
            : new MessageResponse.QuoteResponse(
                quote.seq(),
                quote.senderId().value(),
                quote.text(),
                quote.recalled(),
                marker(quote.attachment(), quote.post())),
        it.recalled(),
        links.attachments(it.attachments()),
        system(it.system()),
        it.sharedPostId());
  }

  /** Thứ đứng thay chữ ở trích dẫn và dòng cuối: loại file đầu, hoặc {@code POST} khi mang bài. */
  static String marker(AttachmentKind file, boolean post) {
    if (post) {
      return "POST";
    }
    return file == null ? null : file.name();
  }

  static MessagePageResponse.PersonResponse person(Person it) {
    return new MessagePageResponse.PersonResponse(
        it.userId().value(),
        it.username(),
        it.displayName(),
        new ConversationResponse.AvatarResponse(it.url512(), it.url128()));
  }

  static SystemResponse system(SystemLine it) {
    return it == null
        ? null
        : new SystemResponse(
            it.action().name(),
            it.shown().stream().map(UserId::value).toList(),
            it.count(),
            it.name(),
            it.newAdminId() == null ? null : it.newAdminId().value());
  }
}
