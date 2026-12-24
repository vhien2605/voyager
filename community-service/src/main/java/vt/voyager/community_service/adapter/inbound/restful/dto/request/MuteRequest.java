package vt.voyager.community_service.adapter.inbound.restful.dto.request;

import jakarta.validation.constraints.NotNull;

public record MuteRequest(@NotNull Boolean muted) {}
