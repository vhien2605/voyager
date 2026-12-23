package vt.voyager.user_service.domain.repository;

import java.util.Optional;
import vt.voyager.user_service.domain.value.PublicProfile;
import vt.voyager.user_service.domain.value.UserId;

/** Mọi truy vấn chỉ trả người mà {@code viewer} được phép tìm thấy. */
public interface PublicProfileRepository {
  Optional<PublicProfile> findById(UserId viewer, UserId target);

  /** {@code key} là tên đang dùng, viết thường. */
  Optional<PublicProfile> findByUsername(UserId viewer, String key);
}
