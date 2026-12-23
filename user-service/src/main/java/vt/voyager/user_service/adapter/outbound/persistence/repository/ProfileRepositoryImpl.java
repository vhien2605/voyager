package vt.voyager.user_service.adapter.outbound.persistence.repository;

import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.entity.JpaProfile;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.repository.SpringDataProfileRepository;
import vt.voyager.user_service.adapter.outbound.persistence.mapper.ProfileMapper;
import vt.voyager.user_service.domain.aggregate.Profile;
import vt.voyager.user_service.domain.repository.ProfileRepository;
import vt.voyager.user_service.domain.value.ProfileVisibility;
import vt.voyager.user_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class ProfileRepositoryImpl implements ProfileRepository {
  private final SpringDataProfileRepository jpa;

  @Override
  public Optional<Profile> findById(UserId userId) {
    return jpa.findById(userId.value()).map(ProfileMapper::toDomain);
  }

  @Override
  public Profile update(Profile profile) {
    var entity = jpa.findById(profile.userId().value()).orElseThrow();
    entity.apply(profile);
    // Phiên bản chỉ tăng khi ghi xuống database.
    jpa.flush();
    return ProfileMapper.toDomain(entity);
  }

  @Override
  public boolean changeVisibility(UserId userId, ProfileVisibility visibility) {
    return jpa.changeVisibility(userId.value(), visibility.name()) == 1;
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
