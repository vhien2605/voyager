package vt.voyager.user_service.application.port.inbound;

import vt.voyager.user_service.application.dto.GetMyProfileCommand;
import vt.voyager.user_service.application.dto.ProfileResult;

public interface ProfileQueryPort {
  ProfileResult getMyProfile(GetMyProfileCommand command);
}
