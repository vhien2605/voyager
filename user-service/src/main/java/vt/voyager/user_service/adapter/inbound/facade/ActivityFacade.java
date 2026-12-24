package vt.voyager.user_service.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.ActivityPageResponse;
import vt.voyager.user_service.application.dto.ActivityQuery;
import vt.voyager.user_service.application.port.inbound.ActivityPort;

@Component
@RequiredArgsConstructor
public class ActivityFacade {
  private final ActivityPort activities;

  @Transactional(readOnly = true)
  public ActivityPageResponse myActivities(UUID userId, int page, int size) {
    var result = activities.myActivities(new ActivityQuery(userId, page, size));
    return new ActivityPageResponse(
        result.items().stream()
            .map(it -> new ActivityPageResponse.Item(it.type(), it.occurredAt()))
            .toList(),
        result.page(),
        result.size(),
        result.total());
  }

  /** Không @Transactional: đọc Keycloak trước, phần ghi có giao dịch riêng. */
  public void recordAccountEvents() {
    activities.recordAccountEvents();
  }
}
