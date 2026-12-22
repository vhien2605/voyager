package vt.voyager.user_service.adapter.inbound.facade;

import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.ProfileResponse;
import vt.voyager.user_service.application.dto.GetMyProfileCommand;
import vt.voyager.user_service.application.dto.ProfileResult;
import vt.voyager.user_service.application.port.inbound.ProfileQueryPort;

@Component
public class ProfileFacade {
  private final ProfileQueryPort profiles;

  public ProfileFacade(ProfileQueryPort profiles) {
    this.profiles = profiles;
  }

  @Transactional
  public ProfileResponse getMyProfile(UUID userId, String email, String name) {
    ProfileResult result =
        profiles.getMyProfile(new GetMyProfileCommand(userId, email, name));
    return new ProfileResponse(
        result.userId(),
        result.email(),
        result.displayName(),
        result.language(),
        result.currency(),
        result.consents());
  }
}
