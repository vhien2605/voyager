package vt.voyager.recommend_service.application.port.outbound;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import vt.voyager.recommend_service.application.dto.ChangesCursor;
import vt.voyager.recommend_service.application.dto.ChangesPage;
import vt.voyager.recommend_service.application.dto.SourceMessage;
import vt.voyager.recommend_service.domain.value.MessageRef;

/** API nội bộ của messaging-service. Lỗi thì ném, không bao giờ trả thiếu. */
public interface MessageSourcePort {

  /** Tin không còn nữa thì vắng trong kết quả. Tối đa 100 mã. */
  List<SourceMessage> lookup(List<MessageRef> messages);

  ChangesPage changes(ChangesCursor cursor, int size);

  List<UUID> removedConversations(Instant since);
}
