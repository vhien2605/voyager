package vt.voyager.user_service.application.dto;

import java.util.List;
import java.util.UUID;
import vt.voyager.user_service.domain.value.PublicProfile;
import vt.voyager.user_service.domain.value.TravelPreference;

/** Bốn trường cuối trống khi người xem chỉ được thấy phần rút gọn. */
public record PublicProfileResult(
    UUID userId,
    String username,
    String displayName,
    String avatarUrl512,
    String avatarUrl128,
    String relationship,
    boolean following,
    String bio,
    String location,
    List<String> styles,
    List<String> interests) {

  public static PublicProfileResult summary(PublicProfile profile) {
    return of(profile, null, null, null, null);
  }

  public static PublicProfileResult full(PublicProfile profile, TravelPreference preference) {
    return of(
        profile,
        profile.bio(),
        profile.location(),
        preference.styles().stream().map(Enum::name).toList(),
        preference.interests().stream().map(Enum::name).toList());
  }

  private static PublicProfileResult of(
      PublicProfile profile,
      String bio,
      String location,
      List<String> styles,
      List<String> interests) {
    return new PublicProfileResult(
        profile.userId().value(),
        profile.username(),
        profile.displayName(),
        profile.avatarUrl512(),
        profile.avatarUrl128(),
        profile.relationship().name(),
        profile.following(),
        bio,
        location,
        styles,
        interests);
  }
}
