package vt.voyager.user_service.domain;

import java.util.Optional;

public interface ProfileRepository {
  Optional<Profile> findById(UserId userId);

  /** Không làm gì nếu hồ sơ đã tồn tại, kể cả khi request khác vừa tạo. */
  void createIfAbsent(Profile profile);
}
