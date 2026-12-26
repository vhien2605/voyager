package vt.voyager.community_service.adapter.inbound.restful.dto.request;

import java.util.List;
import java.util.UUID;

public record PostCopiesRequest(List<UUID> ids) {}
