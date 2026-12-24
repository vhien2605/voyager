package vt.voyager.community_service.adapter.inbound.restful.dto.request;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record OpenDirectRequest(@NotNull UUID userId) {}
