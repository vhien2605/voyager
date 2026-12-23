package vt.voyager.user_service.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.PublicAvatarResponse;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.PublicProfileResponse;
import vt.voyager.user_service.application.dto.PublicProfileResult;
import vt.voyager.user_service.application.port.inbound.PublicProfilePort;

@Component
@RequiredArgsConstructor
public class PublicProfileFacade {
  private final PublicProfilePort people;

  @Transactional(readOnly = true)
  public PublicProfileResponse view(UUID viewer, UUID target) {
    return toResponse(people.view(viewer, target));
  }

  @Transactional(readOnly = true)
  public PublicProfileResponse viewByUsername(UUID viewer, String username) {
    return toResponse(people.viewByUsername(viewer, username));
  }

  private static PublicProfileResponse toResponse(PublicProfileResult result) {
    return new PublicProfileResponse(
        result.userId(),
        result.username(),
        result.displayName(),
        new PublicAvatarResponse(result.avatarUrl512(), result.avatarUrl128()),
        result.relationship(),
        result.following(),
        result.bio(),
        result.location(),
        result.styles(),
        result.interests());
  }
}
