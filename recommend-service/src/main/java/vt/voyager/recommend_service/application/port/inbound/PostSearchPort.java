package vt.voyager.recommend_service.application.port.inbound;

import java.util.List;
import vt.voyager.recommend_service.application.dto.PostHit;
import vt.voyager.recommend_service.application.dto.PostQuery;

public interface PostSearchPort {

  /** Mới nhất trước, sau {@code after} nếu có. */
  List<PostHit> search(PostQuery query);
}
