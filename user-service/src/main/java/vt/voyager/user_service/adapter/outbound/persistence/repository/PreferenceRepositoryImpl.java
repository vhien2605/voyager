package vt.voyager.user_service.adapter.outbound.persistence.repository;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.entity.JpaPreference;
import vt.voyager.user_service.adapter.outbound.persistence.jpa.repository.SpringDataPreferenceRepository;
import vt.voyager.user_service.domain.repository.PreferenceRepository;
import vt.voyager.user_service.domain.value.TravelPreference;
import vt.voyager.user_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class PreferenceRepositoryImpl implements PreferenceRepository {
  private final SpringDataPreferenceRepository jpa;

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
    jpa.save(
        new JpaPreference(
            userId.value(),
            preference.budgetMinor(),
            preference.budgetCurrency(),
            new HashSet<>(preference.styles()),
            new HashSet<>(preference.interests())));
  }
}
