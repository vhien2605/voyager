package vt.voyager.user_service.application.port.inbound;

import java.util.Map;
import vt.voyager.user_service.application.dto.ChangeUsernameCommand;
import vt.voyager.user_service.application.dto.ChangeVisibilityCommand;
import vt.voyager.user_service.application.dto.PreferenceResult;
import vt.voyager.user_service.application.dto.ProfileResult;
import vt.voyager.user_service.application.dto.PutMyConsentCommand;
import vt.voyager.user_service.application.dto.PutMyPreferencesCommand;
import vt.voyager.user_service.application.dto.UpdateMyProfileCommand;

public interface ProfileCommandPort {
  ProfileResult updateMyProfile(UpdateMyProfileCommand command);

  ProfileResult changeMyUsername(ChangeUsernameCommand command);

  ProfileResult changeMyVisibility(ChangeVisibilityCommand command);

  PreferenceResult putMyPreferences(PutMyPreferencesCommand command);

  /** Trả về quyền của cả bốn nhóm sau khi đổi. */
  Map<String, Boolean> putMyConsent(PutMyConsentCommand command);
}
