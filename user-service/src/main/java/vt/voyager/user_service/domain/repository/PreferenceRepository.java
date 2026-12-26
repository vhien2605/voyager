package vt.voyager.user_service.domain.repository;

import java.util.List;
import java.util.Optional;
import vt.voyager.user_service.domain.value.Interest;
import vt.voyager.user_service.domain.value.TravelPreference;
import vt.voyager.user_service.domain.value.UserId;

public interface PreferenceRepository {
  Optional<TravelPreference> findById(UserId userId);

  /** Thay toàn bộ. */
  void save(UserId userId, TravelPreference preference);

  /** Chỉ thay danh sách sở thích. */
  void saveInterests(UserId userId, List<Interest> interests);
}
