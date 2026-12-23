package vt.voyager.user_service.adapter.inbound.restful.dto.response;

import java.util.List;

public record PeoplePageResponse(List<PersonResponse> items, boolean hasNext) {}
