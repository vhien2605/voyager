package vt.voyager.user_service.adapter.inbound.restful.dto.response;

import java.util.List;

/** Sở thích của chính mình, kèm hai lựa chọn về bảng tin. */
public record MyPreferencesResponse(
    List<String> styles,
    List<String> interests,
    Long budgetMinor,
    String budgetCurrency,
    boolean personalized,
    boolean inviteDismissed) {}
