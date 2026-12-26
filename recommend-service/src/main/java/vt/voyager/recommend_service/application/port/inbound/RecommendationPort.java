package vt.voyager.recommend_service.application.port.inbound;

import java.util.List;
import java.util.UUID;
import vt.voyager.recommend_service.application.dto.RecommendationQuery;

public interface RecommendationPort {

  List<UUID> recommend(RecommendationQuery query);
}
