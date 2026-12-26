package vt.voyager.user_service.application.port.inbound;

import java.util.List;
import java.util.Map;
import java.util.UUID;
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

  /** Chỉ thay danh sách sở thích; phong cách và ngân sách giữ nguyên. */
  PreferenceResult putMyInterests(UUID userId, List<String> interests);

  void changeMyPersonalization(UUID userId, Boolean enabled);

  /** Chỉ nhận {@code true}: đã bỏ qua thẻ mời thì không đưa nó trở lại. */
  void dismissMyInvite(UUID userId, Boolean dismissed);

  /** Trả về quyền của cả bốn nhóm sau khi đổi. */
  Map<String, Boolean> putMyConsent(PutMyConsentCommand command);
}
