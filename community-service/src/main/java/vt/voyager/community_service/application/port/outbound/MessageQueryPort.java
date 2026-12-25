package vt.voyager.community_service.application.port.outbound;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vt.voyager.community_service.application.dto.MessageView;
import vt.voyager.community_service.domain.value.ConversationId;
import vt.voyager.community_service.domain.value.MessageId;
import vt.voyager.community_service.domain.value.MessageWindow;
import vt.voyager.community_service.domain.value.UserId;

/** Đọc tin kèm trích dẫn và file cho màn hình. */
public interface MessageQueryPort {
  Optional<MessageView> find(MessageId id);

  Optional<MessageView> findSent(ConversationId conversation, UserId sender, UUID clientMessageId);

  /** Xếp theo số tăng dần. */
  List<MessageView> find(ConversationId conversation, MessageWindow window);
}
