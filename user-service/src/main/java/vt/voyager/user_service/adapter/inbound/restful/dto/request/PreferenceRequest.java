package vt.voyager.user_service.adapter.inbound.restful.dto.request;

import java.util.List;

public record PreferenceRequest(
    List<String> styles, List<String> interests, Long budgetMinor, String budgetCurrency) {}
