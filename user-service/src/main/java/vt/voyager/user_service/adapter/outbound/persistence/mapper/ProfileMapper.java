package vt.voyager.user_service.adapter.outbound.persistence.mapper;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.entity.JpaProfile;
import vt.voyager.user_service.domain.aggregate.Profile;
import vt.voyager.user_service.domain.value.UserId;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ProfileMapper {
  public static Profile toDomain(JpaProfile entity) {
    return new Profile(
        new UserId(entity.getUserId()),
        entity.getEmail(),
        entity.getDisplayName(),
        entity.getLanguage(),
        entity.getCurrency(),
        entity.getConsents(),
        entity.getBio(),
        entity.getLocation(),
        entity.getPhone(),
        entity.getBirthDate(),
        entity.getVisibility(),
        entity.getVersion(),
        entity.isPersonalized(),
        entity.isInviteDismissed());
  }
}
