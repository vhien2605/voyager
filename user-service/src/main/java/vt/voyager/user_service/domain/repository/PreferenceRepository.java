package vt.voyager.user_service.domain.repository;

import java.util.Optional;
import vt.voyager.user_service.domain.value.TravelPreference;
import vt.voyager.user_service.domain.value.UserId;

public interface PreferenceRepository {
  Optional<TravelPreference> findById(UserId userId);

  /** Thay toàn bộ. */
  void save(UserId userId, TravelPreference preference);
}
