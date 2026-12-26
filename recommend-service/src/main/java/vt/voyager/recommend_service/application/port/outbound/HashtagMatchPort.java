package vt.voyager.recommend_service.application.port.outbound;

import java.util.List;
import vt.voyager.recommend_service.application.dto.TagCount;

public interface HashtagMatchPort {

  List<TagCount> startingWith(String prefix, List<String> excludedTags, int size);

  List<TagCount> trending(List<String> excludedTags, int minPeople, int size);
}
