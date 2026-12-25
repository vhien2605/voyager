package vt.voyager.community_service.adapter.inbound.restful.dto.request;

import jakarta.validation.constraints.NotNull;

public record MarkReadRequest(@NotNull Long seq) {}
