package vt.voyager.user_service.adapter.inbound.restful.dto.response;

import java.util.List;

public record FeedProfileResponse(
    List<String> interests, List<String> styles, boolean personalized) {}
