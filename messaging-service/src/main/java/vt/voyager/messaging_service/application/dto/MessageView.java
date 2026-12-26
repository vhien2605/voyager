package vt.voyager.messaging_service.application.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import vt.voyager.messaging_service.domain.aggregate.Message;
import vt.voyager.messaging_service.domain.value.MessageKind;
import vt.voyager.messaging_service.domain.value.SystemLine;
import vt.voyager.messaging_service.domain.value.UserId;

/** Một tin như màn hình cần: kèm trích dẫn và file. */
public record MessageView(
    long seq,
    UserId senderId,
    UUID clientMessageId,
    MessageKind kind,
    String text,
    Instant sentAt,
    boolean recalled,
    Quote replyTo,
    List<AttachmentView> attachments,
    SystemLine system,
    UUID sharedPostId) {

  /** Tin vừa ghi, không trích dẫn và không file: trả ngay, không đọc lại. */
  public static MessageView of(Message message) {
    return new MessageView(
        message.id().seq(),
        message.sender(),
        message.clientMessageId(),
        message.kind(),
        message.text(),
        message.sentAt(),
        message.recalled(),
        null,
        List.of(),
        message.line(),
        message.sharedPostId());
  }
}
