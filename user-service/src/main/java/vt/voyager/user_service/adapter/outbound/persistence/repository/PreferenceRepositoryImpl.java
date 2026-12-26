package vt.voyager.user_service.adapter.outbound.persistence.repository;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.entity.JpaPreference;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.repository.SpringDataPreferenceRepository;
import vt.voyager.user_service.domain.repository.PreferenceRepository;
import vt.voyager.user_service.domain.value.Interest;
import vt.voyager.user_service.domain.value.TravelPreference;
import vt.voyager.user_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class PreferenceRepositoryImpl implements PreferenceRepository {
  private final SpringDataPreferenceRepository jpa;
  private final NamedParameterJdbcTemplate jdbc;

  @Override
  public Optional<TravelPreference> findById(UserId userId) {
    return jpa.findById(userId.value())
        .map(
            entity ->
                new TravelPreference(
                    List.copyOf(entity.getStyles()),
                    List.copyOf(entity.getInterests()),
                    entity.getBudgetMinor(),
                    entity.getBudgetCurrency()));
  }

  @Override
  public void save(UserId userId, TravelPreference preference) {
    lock(userId);
    jpa.save(
        new JpaPreference(
            userId.value(),
            preference.budgetMinor(),
            preference.budgetCurrency(),
            new HashSet<>(preference.styles()),
            new HashSet<>(preference.interests())));
  }

  @Override
  public void saveInterests(UserId userId, List<Interest> interests) {
    lock(userId);
    var user = Map.of("user", userId.value());
    jdbc.update("delete from user_interests where user_id = :user", user);
    jdbc.batchUpdate(
        "insert into user_interests (user_id, interest) values (:user, :interest)",
        interests.stream()
            .map(it -> Map.of("user", userId.value(), "interest", it.name()))
            .toArray(Map[]::new));
  }

  /**
   * Tạo dòng nếu chưa có và khoá tới hết giao dịch. Hai máy cùng thay danh sách đi lần lượt, không
   * trộn hai danh sách (write skew) và không cùng chèn một dòng.
   */
  private void lock(UserId userId) {
    jdbc.update(
        "insert into user_preferences (user_id) values (:user)"
            + " on conflict (user_id) do update set user_id = excluded.user_id",
        Map.of("user", userId.value()));
  }
}
