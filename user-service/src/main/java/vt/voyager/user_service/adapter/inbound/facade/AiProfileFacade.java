package vt.voyager.user_service.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.AiProfileResponse;
import vt.voyager.user_service.application.dto.AiProfileResult;
import vt.voyager.user_service.application.port.inbound.AiProfileQueryPort;

@Component
@RequiredArgsConstructor
public class AiProfileFacade {
  private final AiProfileQueryPort profiles;

  @Transactional(readOnly = true)
  public AiProfileResponse getProfile(UUID userId) {
    AiProfileResult result = profiles.getProfileForAi(userId);
    var basics = result.profile();
    var interests = result.interests();
    var budget = result.budget();
    var activity = result.activity();
    return new AiProfileResponse(
        result.userId(),
        basics == null
            ? null
            : new AiProfileResponse.Basics(
                basics.displayName(),
                basics.bio(),
                basics.location(),
                basics.language(),
                basics.currency()),
        interests == null
            ? null
            : new AiProfileResponse.Interests(interests.styles(), interests.interests()),
        budget == null
            ? null
            : new AiProfileResponse.Budget(budget.budgetMinor(), budget.budgetCurrency()),
        activity == null
            ? null
            : activity.stream()
                .map(it -> new AiProfileResponse.Activity(it.type(), it.occurredAt()))
                .toList());
  }
}
