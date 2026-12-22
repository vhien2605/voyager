package vt.voyager.user_service.adapter.outbound.persistence.repository;

import java.util.Optional;
import org.springframework.stereotype.Repository;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.entity.JpaProfile;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.repository.SpringDataProfileRepository;
import vt.voyager.user_service.adapter.outbound.persistence.mapper.ProfileMapper;
import vt.voyager.user_service.domain.aggregate.Profile;
import vt.voyager.user_service.domain.repository.ProfileRepository;
import vt.voyager.user_service.domain.value.UserId;

@Repository
public class ProfileRepositoryImpl implements ProfileRepository {
  private final SpringDataProfileRepository jpa;

  public ProfileRepositoryImpl(SpringDataProfileRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public Optional<Profile> findById(UserId userId) {
    return jpa.findById(userId.value()).map(ProfileMapper::toDomain);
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
}
