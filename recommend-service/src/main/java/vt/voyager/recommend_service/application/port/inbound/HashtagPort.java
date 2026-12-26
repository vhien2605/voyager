package vt.voyager.recommend_service.application.port.inbound;

import java.util.List;
import vt.voyager.recommend_service.application.dto.TagCount;

public interface HashtagPort {

  List<TagCount> suggest(String prefix, List<String> excludedTags, int size);

  List<TagCount> trending(List<String> excludedTags, int minPeople, int size);

  /** Một lượt đọc số người của mọi hashtag, nếu tới hạn. */
  void sync();
}
