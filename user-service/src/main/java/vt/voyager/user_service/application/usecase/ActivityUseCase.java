package vt.voyager.user_service.application.usecase;

import java.time.Clock;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import vt.voyager.user_service.application.dto.ActivityPageResult;
import vt.voyager.user_service.application.dto.ActivityQuery;
import vt.voyager.user_service.application.port.inbound.ActivityPort;
import vt.voyager.user_service.domain.exception.InvalidFieldException;
import vt.voyager.user_service.domain.port.IdentityProviderPort;
import vt.voyager.user_service.application.port.outbound.ActivityQueryPort;
import vt.voyager.user_service.domain.repository.ActivityRepository;
import vt.voyager.user_service.domain.value.UserId;

@RequiredArgsConstructor
public class ActivityUseCase implements ActivityPort {
  private static final int MAX_SIZE = 100;
  /** Đọc lại một ngày để không mất sự kiện khi service tạm ngừng; trùng thì bỏ qua. */
  private static final Duration WINDOW = Duration.ofDays(1);

  private final ActivityRepository activities;
  private final ActivityQueryPort history;
  private final IdentityProviderPort identityProvider;
  private final Clock clock;

  @Override
  public ActivityPageResult myActivities(ActivityQuery query) {
    if (query.page() < 0) {
      throw new InvalidFieldException("page");
    }
    if (query.size() < 1 || query.size() > MAX_SIZE) {
      throw new InvalidFieldException("size");
    }
    var page = history.page(new UserId(query.userId()), query.page(), query.size());
    return new ActivityPageResult(
        page.items().stream()
            .map(it -> new ActivityPageResult.Item(it.type().name(), it.occurredAt()))
            .toList(),
        query.page(),
        query.size(),
        page.total());
  }

  @Override
  public void recordAccountEvents() {
    activities.appendAllOnce(
        identityProvider.accountEventsSince(clock.instant().minus(WINDOW)));
  }
}
