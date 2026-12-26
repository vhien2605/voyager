package vt.voyager.community_service.application.usecase;

import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.port.inbound.HashtagModerationPort;
import vt.voyager.community_service.domain.repository.HashtagModerationRepository;
import vt.voyager.community_service.domain.value.Hashtags;
import vt.voyager.community_service.domain.value.UserId;

@RequiredArgsConstructor
public class HashtagModerationUseCase implements HashtagModerationPort {
  private final HashtagModerationRepository moderations;
  private final Clock clock;

  @Override
  public void hide(UUID moderator, String tag) {
    var moderation = moderations.lock(Hashtags.searched(tag));
    // Giờ lấy sau khi có khoá, nên nhật ký theo đúng thứ tự các lần đổi.
    moderation
        .hide(new UserId(moderator), clock.instant())
        .ifPresent(it -> moderations.save(moderation, it));
  }

  @Override
  public void show(UUID moderator, String tag) {
    var moderation = moderations.lock(Hashtags.searched(tag));
    moderation
        .show(new UserId(moderator), clock.instant())
        .ifPresent(it -> moderations.save(moderation, it));
  }

  @Override
  public boolean hidden(String tag) {
    return moderations.hidden(Hashtags.searched(tag));
  }
}
