package vt.voyager.community_service.adapter.inbound.restful.dto.response;

import java.util.List;
import java.util.UUID;

public record PostCopyPageResponse(List<PostCopiesResponse.Copy> items, UUID next) {}
