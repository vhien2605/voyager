package vt.voyager.user_service.adapter.inbound.restful.dto.request;

import java.util.List;
import java.util.UUID;

public record UserCopiesRequest(List<UUID> ids) {}
