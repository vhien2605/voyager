package vt.voyager.recommend_service.application.port.outbound;

import java.util.List;
import vt.voyager.recommend_service.application.dto.PostHit;
import vt.voyager.recommend_service.application.dto.PostQuery;

public interface PostMatchPort {

  List<PostHit> match(PostQuery query);
}
