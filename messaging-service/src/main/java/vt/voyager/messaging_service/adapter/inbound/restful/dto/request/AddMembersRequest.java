package vt.voyager.messaging_service.adapter.inbound.restful.dto.request;

import java.util.List;
import java.util.UUID;

public record AddMembersRequest(List<UUID> userIds) {}
