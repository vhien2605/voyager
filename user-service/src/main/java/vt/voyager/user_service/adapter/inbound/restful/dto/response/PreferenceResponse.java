package vt.voyager.user_service.adapter.inbound.restful.dto.response;

import java.util.List;

public record PreferenceResponse(
    List<String> styles, List<String> interests, Long budgetMinor, String budgetCurrency) {}
