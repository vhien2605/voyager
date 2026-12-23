package vt.voyager.user_service.domain.repository;

import java.util.Optional;
import vt.voyager.user_service.domain.aggregate.Profile;
import vt.voyager.user_service.domain.value.UserId;

public interface ProfileRepository {
  Optional<Profile> findById(UserId userId);

  /** Không làm gì nếu hồ sơ đã tồn tại, kể cả khi request khác vừa tạo. */
  void createIfAbsent(Profile profile);

  /** Ghi phần sửa được của hồ sơ đã tồn tại, trả hồ sơ với phiên bản mới. */
  Profile update(Profile profile);
}
