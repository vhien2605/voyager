package vt.voyager.user_service.adapter.outbound.persistence.repository;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.entity.JpaProfile;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.repository.SpringDataProfileRepository;
import vt.voyager.user_service.adapter.outbound.persistence.mapper.ProfileMapper;
import vt.voyager.user_service.domain.aggregate.Profile;
import vt.voyager.user_service.domain.repository.ProfileRepository;
import vt.voyager.user_service.domain.value.EmailChange;
import vt.voyager.user_service.domain.value.ProfileVisibility;
import vt.voyager.user_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class ProfileRepositoryImpl implements ProfileRepository {
  private final SpringDataProfileRepository jpa;
  private final TransactionTemplate transaction;

  @Override
  public Optional<Profile> findById(UserId userId) {
    return jpa.findById(userId.value()).map(ProfileMapper::toDomain);
  }

  @Override
  public Optional<String> findEmail(UserId userId) {
    return jpa.findEmail(userId.value());
  }

  @Override
  public Optional<UserId> findUserIdByEmail(String email) {
    return jpa.findUserIdByEmail(email).map(UserId::new);
  }

  @Override
  public boolean changeEmails(List<EmailChange> changes) {
    // Cùng thứ tự khoá dòng ở mọi request nên hai người đổi chỗ không deadlock.
    var ordered =
        changes.stream().sorted(Comparator.comparing(it -> it.userId().value())).toList();
    try {
      return transaction.execute(
          status -> {
            // Email là unique: nhả hết địa chỉ cũ trước, rồi mới gán địa chỉ mới.
            for (var change : ordered) {
              if (jpa.changeEmail(change.userId().value(), change.from(), parked(change)) == 0) {
                status.setRollbackOnly();
                return false;
              }
            }
            ordered.forEach(
                change ->
                    jpa.changeEmail(change.userId().value(), parked(change), change.to()));
            return true;
          });
    } catch (DataIntegrityViolationException | ConcurrencyFailureException e) {
      return false;
    }
  }

  /** Giá trị tạm, không ra khỏi giao dịch. */
  private static String parked(EmailChange change) {
    return change.userId().value() + "@moving.invalid";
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
  public void changePersonalized(UserId userId, boolean personalized) {
    jpa.changePersonalized(userId.value(), personalized);
  }

  @Override
  public void dismissInvite(UserId userId) {
    jpa.dismissInvite(userId.value());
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
