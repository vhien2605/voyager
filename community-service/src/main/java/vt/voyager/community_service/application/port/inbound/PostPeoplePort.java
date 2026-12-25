package vt.voyager.community_service.application.port.inbound;

import java.util.List;
import java.util.UUID;
import vt.voyager.community_service.domain.value.Person;

public interface PostPeoplePort {
  /** Người gợi ý khi gõ {@code @} ở một bài: người đăng rồi người có bình luận đang hiện. */
  List<Person> suggest(UUID me, boolean moderator, UUID postId, String q);
}
