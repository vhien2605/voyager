package vt.voyager.user_service.adapter.inbound.restful.dto.request;

public record PeopleSearchRequest(String q, Integer page, Integer size) {}
