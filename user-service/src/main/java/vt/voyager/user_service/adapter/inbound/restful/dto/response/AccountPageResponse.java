package vt.voyager.user_service.adapter.inbound.restful.dto.response;

import java.util.List;

public record AccountPageResponse(List<AccountResponse> items, int page, int size, long total) {}
