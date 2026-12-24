package vt.voyager.user_service.adapter.outbound.persistence.repository;

import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.entity.JpaAvatar;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.repository.SpringDataAvatarRepository;
import vt.voyager.user_service.domain.aggregate.Avatar;
import vt.voyager.user_service.domain.repository.AvatarRepository;
import vt.voyager.user_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class AvatarRepositoryImpl implements AvatarRepository {
  private final SpringDataAvatarRepository jpa;

  @Override
  public Optional<Avatar> findById(UserId userId) {
    return jpa.findById(userId.value())
        .map(
            it ->
                new Avatar(
                    userId,
                    it.getRequestSeq(),
                    it.getStatus(),
                    it.getAssetId(),
                    it.getUrl512(),
                    it.getUrl128(),
                    it.getError()));
  }

  @Override
  public void save(Avatar avatar) {
    var entity =
        jpa.findById(avatar.userId().value())
            .orElseGet(() -> new JpaAvatar(avatar.userId().value()));
    entity.apply(avatar);
    jpa.save(entity);
  }
}
