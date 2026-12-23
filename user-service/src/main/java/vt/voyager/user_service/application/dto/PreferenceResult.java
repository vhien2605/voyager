package vt.voyager.user_service.application.dto;

import java.util.List;
import vt.voyager.user_service.domain.value.TravelPreference;

public record PreferenceResult(
    List<String> styles, List<String> interests, Long budgetMinor, String budgetCurrency) {

  public static PreferenceResult from(TravelPreference preference) {
    return new PreferenceResult(
        preference.styles().stream().map(Enum::name).toList(),
        preference.interests().stream().map(Enum::name).toList(),
        preference.budgetMinor(),
        preference.budgetCurrency());
  }
}
