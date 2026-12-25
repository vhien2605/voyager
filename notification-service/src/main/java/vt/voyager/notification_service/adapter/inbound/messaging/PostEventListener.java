package vt.voyager.notification_service.adapter.inbound.messaging;

import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import vt.voyager.notification_service.adapter.configuration.MessagingConfig;
import vt.voyager.notification_service.adapter.inbound.facade.PostEventFacade;
import vt.voyager.notification_service.domain.value.ContentKind;
import vt.voyager.notification_service.domain.value.NoticeReason;

@Slf4j
@Component
@RequiredArgsConstructor
public class PostEventListener {
  private final PostEventFacade facade;
  private final RetryingConsumer events;

  @RabbitListener(queues = MessagingConfig.POST_QUEUE, ackMode = "MANUAL")
  public void onEvent(Message message, Channel channel) throws IOException {
    events.consume(message, channel, MessagingConfig.POST_QUEUE + ".retry", this::parse);
  }

  /** Đọc hết các trường trước, để message hỏng không bị coi là lỗi xử lý. */
  private Runnable parse(JsonNode envelope) {
    UUID event = id(envelope, "eventId");
    Instant at = Instant.parse(envelope.required("occurredAt").asString());
    String type = envelope.required("type").asString();
    JsonNode it = envelope.required("payload");
    return switch (type) {
      case "post.reaction.changed" -> {
        UUID post = id(it, "postId");
        UUID comment = optionalId(it, "commentId");
        UUID owner = id(it, "ownerId");
        UUID actor = id(it, "actorId");
        boolean present = it.required("present").booleanValue();
        long revision = it.required("revision").longValue();
        yield () ->
            facade.reactionChanged(event, at, post, comment, owner, actor, present, revision);
      }
      case "post.comment.created" -> {
        UUID post = id(it, "postId");
        UUID comment = id(it, "commentId");
        UUID root = optionalId(it, "rootId");
        UUID actor = id(it, "actorId");
        var notices = new LinkedHashMap<UUID, NoticeReason>();
        for (var notice : it.required("notices")) {
          // Một người chỉ một thông báo cho một việc: lý do đứng sau thắng.
          notices.merge(
              id(notice, "recipientId"),
              NoticeReason.valueOf(notice.required("reason").asString()),
              (one, other) -> one.compareTo(other) >= 0 ? one : other);
        }
        yield () -> facade.commentCreated(event, at, post, comment, root, actor, notices);
      }
      case "post.comment.deleted" -> {
        UUID post = id(it, "postId");
        List<UUID> comments = ids(it, "commentIds");
        yield () -> facade.commentsDeleted(event, post, comments);
      }
      case "post.mentioned" -> {
        UUID post = id(it, "postId");
        UUID comment = optionalId(it, "commentId");
        UUID actor = id(it, "actorId");
        List<UUID> recipients = ids(it, "recipientIds");
        yield () -> facade.mentioned(event, at, post, comment, actor, recipients);
      }
      case "post.content.removed" -> {
        UUID recipient = id(it, "recipientId");
        var kind = ContentKind.valueOf(it.required("contentKind").asString());
        Instant contentAt = Instant.parse(it.required("contentAt").asString());
        yield () -> facade.contentRemoved(event, at, recipient, kind, contentAt);
      }
      default -> () -> log.warn("Bỏ qua event loại chưa biết: {}", type);
    };
  }

  private static UUID id(JsonNode node, String field) {
    return UUID.fromString(node.required(field).asString());
  }

  private static UUID optionalId(JsonNode node, String field) {
    var value = node.path(field);
    return value.isNull() || value.isMissingNode() ? null : UUID.fromString(value.asString());
  }

  private static List<UUID> ids(JsonNode node, String field) {
    var ids = new ArrayList<UUID>();
    for (var one : node.required(field)) {
      ids.add(UUID.fromString(one.asString()));
    }
    return ids;
  }
}
