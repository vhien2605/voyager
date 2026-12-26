package vt.voyager.user_service.domain.aggregate;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import vt.voyager.user_service.domain.value.DataGroup;
import vt.voyager.user_service.domain.value.PlainText;
import vt.voyager.user_service.domain.value.ProfileDetails;
import vt.voyager.user_service.domain.value.ProfileVisibility;
import vt.voyager.user_service.domain.value.UserId;

public record Profile(
    UserId userId,
    String email,
    String displayName,
    String language,
    String currency,
    Map<DataGroup, Boolean> consents,
    String bio,
    String location,
    String phone,
    LocalDate birthDate,
    ProfileVisibility visibility,
    long version,
    boolean personalized,
    boolean inviteDismissed)
    implements Aggregate<UserId> {

  private static final int MAX_DISPLAY_NAME = 100;

  public Profile {
    Objects.requireNonNull(userId, "userId");
    Objects.requireNonNull(email, "email");
    Objects.requireNonNull(displayName, "displayName");
    consents = Map.copyOf(consents);
  }

  public static Profile create(UserId userId, String email, String name) {
    Objects.requireNonNull(email, "email");
    // Tên từ nhà cung cấp định danh: không được làm lần đăng nhập đầu thất bại.
    String displayName = usableName(name);
    if (displayName == null) {
      displayName = usableName(email.split("@")[0]);
    }
    if (displayName == null) {
      displayName = "user";
    }
    var allGranted =
        Arrays.stream(DataGroup.values())
            .collect(Collectors.toMap(Function.identity(), group -> true));
    return new Profile(
        userId, email, displayName, "vi", "VND", allGranted, null, null, null, null,
        ProfileVisibility.MEMBERS, 0, true, false);
  }

  private static String usableName(String name) {
    if (name == null) {
      return null;
    }
    String cleaned = PlainText.clean(name);
    if (cleaned.length() > MAX_DISPLAY_NAME) {
      // Không chẻ đôi một ký tự ngoài BMP.
      int end =
          Character.isHighSurrogate(cleaned.charAt(MAX_DISPLAY_NAME - 1))
              ? MAX_DISPLAY_NAME - 1
              : MAX_DISPLAY_NAME;
      cleaned = PlainText.clean(cleaned.substring(0, end));
    }
    return PlainText.isVisible(cleaned) ? cleaned : null;
  }

  public Profile withConsent(DataGroup group, boolean enabled) {
    var changed = new HashMap<>(consents);
    changed.put(group, enabled);
    return new Profile(
        userId,
        email,
        displayName,
        language,
        currency,
        changed,
        bio,
        location,
        phone,
        birthDate,
        visibility,
        version,
        personalized,
        inviteDismissed);
  }

  /** Không có dòng nào thì coi như chưa cấp. */
  public boolean grants(DataGroup group) {
    return consents.getOrDefault(group, false);
  }

  public Profile withDetails(ProfileDetails details) {
    return new Profile(
        userId,
        email,
        details.displayName(),
        details.language(),
        details.currency(),
        consents,
        details.bio(),
        details.location(),
        details.phone(),
        details.birthDate(),
        visibility,
        version,
        personalized,
        inviteDismissed);
  }

  @Override
  public UserId id() {
    return userId;
  }
}
