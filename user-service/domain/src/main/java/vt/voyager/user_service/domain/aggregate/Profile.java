package vt.voyager.user_service.domain.aggregate;

import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import vt.voyager.user_service.domain.value.DataGroup;
import vt.voyager.user_service.domain.value.UserId;

public record Profile(
    UserId userId,
    String email,
    String displayName,
    String language,
    String currency,
    Map<DataGroup, Boolean> consents) {

  private static final int MAX_DISPLAY_NAME = 100;

  public Profile {
    Objects.requireNonNull(userId, "userId");
    Objects.requireNonNull(email, "email");
    Objects.requireNonNull(displayName, "displayName");
    consents = Map.copyOf(consents);
  }

  public static Profile create(UserId userId, String email, String name) {
    Objects.requireNonNull(email, "email");
    String displayName = name == null || name.isBlank() ? email.split("@")[0] : name.strip();
    if (displayName.length() > MAX_DISPLAY_NAME) {
      displayName = displayName.substring(0, MAX_DISPLAY_NAME);
    }
    var allGranted =
        Arrays.stream(DataGroup.values())
            .collect(Collectors.toMap(Function.identity(), group -> true));
    return new Profile(userId, email, displayName, "vi", "VND", allGranted);
  }
}
