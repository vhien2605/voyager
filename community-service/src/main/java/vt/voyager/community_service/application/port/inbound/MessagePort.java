package vt.voyager.community_service.application.port.inbound;

import java.util.List;
import java.util.UUID;
import vt.voyager.community_service.application.dto.Draft;
import vt.voyager.community_service.application.dto.MessagePage;
import vt.voyager.community_service.application.dto.MessageView;
import vt.voyager.community_service.application.dto.SendCheck;
import vt.voyager.community_service.application.dto.SentMessage;

public interface MessagePort {
  /** Các bước dùng Redis và mạng: gọi ngoài giao dịch. */
  SendCheck check(
      UUID me,
      UUID conversation,
      UUID clientMessageId,
      String text,
      Long replyToSeq,
      List<UUID> attachmentIds,
      UUID sharedPostId);

  /** Gọi trong giao dịch. */
  SentMessage store(Draft draft);

  MessagePage page(UUID me, UUID conversation, Long before, Long after, Long around, Integer size);

  MessageView get(UUID me, UUID conversation, long seq);

  /** Gọi trong giao dịch. */
  void recall(UUID me, UUID conversation, long seq);
}
