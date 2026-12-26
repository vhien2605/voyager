package vt.voyager.community_service.adapter.inbound.restful.dto.request;

/** Từ khoá đi trong thân request để không vào log truy cập. */
public record PostSearchRequest(String q, String cursor, Integer size) {}
