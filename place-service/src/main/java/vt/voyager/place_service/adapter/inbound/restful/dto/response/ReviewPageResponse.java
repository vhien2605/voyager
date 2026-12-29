package vt.voyager.place_service.adapter.inbound.restful.dto.response;

import java.util.List;

public record ReviewPageResponse(List<ReviewResponse> items, String nextCursor) {}
