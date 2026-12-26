package vt.voyager.recommend_service.application.port.outbound;

import java.util.List;
import java.util.UUID;
import vt.voyager.recommend_service.application.dto.MessageHit;
import vt.voyager.recommend_service.domain.value.SearchTerm;

public interface MessageMatchPort {

  List<MessageHit> match(SearchTerm term, List<UUID> conversations, MessageHit after, int size);
}
