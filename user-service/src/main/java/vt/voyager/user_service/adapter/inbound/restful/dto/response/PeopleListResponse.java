package vt.voyager.user_service.adapter.inbound.restful.dto.response;

import java.util.List;

public record PeopleListResponse(List<PersonResponse> items, long total) {}
