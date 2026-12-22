package vt.voyager.user_service.adapter.outbound.persistence;

import java.util.Optional;
import org.springframework.stereotype.Repository;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.SpringDataProfileRepository;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.entity.JpaProfile;
import vt.voyager.user_service.domain.Profile;
import vt.voyager.user_service.domain.ProfileRepository;
import vt.voyager.user_service.domain.UserId;

@Repository
public class ProfileRepositoryImpl implements ProfileRepository {
  private final SpringDataProfileRepository jpa;

  public ProfileRepositoryImpl(SpringDataProfileRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public Optional<Profile> findById(UserId userId) {
    return jpa.findById(userId.value()).map(ProfileRepositoryImpl::toDomain);
  }

  @Override
  public void createIfAbsent(Profile profile) {
    var id = profile.userId().value();
    int inserted =
        jpa.insertIfAbsent(
            id,
            profile.email(),
            profile.displayName(),
            profile.language(),
            profile.currency());
    if (inserted == 1) {
      profile.consents().forEach((group, enabled) -> jpa.insertConsent(id, group.name(), enabled));
    }
  }

  private static Profile toDomain(JpaProfile entity) {
    return new Profile(
        new UserId(entity.getUserId()),
        entity.getEmail(),
        entity.getDisplayName(),
        entity.getLanguage(),
        entity.getCurrency(),
        entity.getConsents());
  }
}
