package vt.voyager.user_service.application.port.inbound;

import vt.voyager.user_service.application.dto.PreferenceResult;
import vt.voyager.user_service.application.dto.ProfileResult;
import vt.voyager.user_service.application.dto.PutMyPreferencesCommand;
import vt.voyager.user_service.application.dto.UpdateMyProfileCommand;

public interface ProfileCommandPort {
  ProfileResult updateMyProfile(UpdateMyProfileCommand command);

  PreferenceResult putMyPreferences(PutMyPreferencesCommand command);
}
