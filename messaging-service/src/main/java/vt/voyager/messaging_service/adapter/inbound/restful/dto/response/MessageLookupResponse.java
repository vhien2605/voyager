package vt.voyager.messaging_service.adapter.inbound.restful.dto.response;

import java.util.List;

public record MessageLookupResponse(List<FeedMessageResponse> items) {}
