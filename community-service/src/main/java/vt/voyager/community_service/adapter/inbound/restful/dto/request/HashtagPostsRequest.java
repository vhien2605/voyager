package vt.voyager.community_service.adapter.inbound.restful.dto.request;

/** Thẻ đi trong thân request để không vào log truy cập. */
public record HashtagPostsRequest(String tag, String cursor, Integer size) {}
