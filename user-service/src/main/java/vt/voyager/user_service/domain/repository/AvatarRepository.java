package vt.voyager.user_service.domain.repository;

import java.util.Optional;
import vt.voyager.user_service.domain.aggregate.Avatar;
import vt.voyager.user_service.domain.value.UserId;

public interface AvatarRepository extends Repository<Avatar> {
  Optional<Avatar> findById(UserId userId);

  void save(Avatar avatar);
}
