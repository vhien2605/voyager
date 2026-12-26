package vt.voyager.community_service.application.port.inbound;

import java.util.List;
import java.util.UUID;
import vt.voyager.community_service.application.dto.HashtagCount;

public interface HashtagSearchPort {
  /** Thẻ bắt đầu bằng chữ đã gõ, cho gợi ý và tab Hashtag. */
  List<HashtagCount> suggest(UUID me, String q, Integer limit);

  List<HashtagCount> trending();
}
